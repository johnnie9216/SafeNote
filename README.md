# 安全記事本 SafeNote

一個簡單、可加密的 Android 記事本。
用來取代已停止維護的「HCK 記事本」，並修正它最大的問題：**HCK 的加密只在 App 裡有效，用檔案總管打開還是看得到原文**。SafeNote 的加密筆記存在手機裡就是亂碼，用什麼開都一樣。

**[⬇ 下載最新版 APK](https://github.com/johnnie9216/SafeNote/releases/latest)**

---

## 安裝

1. 用手機打開上面的下載連結，點 `SafeNote-vX.X.X.apk` 下載
2. 點開下載好的檔案安裝；如果手機說「不允許安裝未知來源的應用程式」，照畫面指示允許瀏覽器安裝即可
3. 第一次開啟時，App 會請你開啟「**允許存取所有檔案**」，這是為了把筆記存在手機的公開資料夾（原因見下方「筆記存在哪裡」）

**更新**：下載新版 APK 直接安裝即可，會覆蓋舊版，筆記不受影響。不需要先解除安裝。

## 功能

**寫筆記**
- 自動儲存：按返回、切換到別的 App、關螢幕時都會存
- 復原上一步、唯讀模式（只看不改，避免誤觸）、不儲存離開
- 每篇筆記自動保留最近 10 個舊版本，可以從「歷史版本」找回
- 刪除的筆記會先進回收桶，可以還原

**找東西**
- 主頁可依修改時間或標題排序，搜尋標題和內文
- 編輯時可以像電腦的 Ctrl+F 一樣查找：標出所有結果、上一個／下一個、顯示「第幾個／共幾個」
- **簡繁互通**：搜「记事」也找得到「記事」，反過來也可以；英文不分大小寫

**加密**
- 每一篇筆記可以各自設定密碼
- 加密後的筆記存成 `.hcke` 檔，裡面只有亂碼；用檔案總管、電腦、其他 App 打開都看不到內容
- 一般筆記改成加密時，會一併清掉它之前未加密的舊版本，不留原文

**備份與換機**
- 「匯出全部」：把所有筆記（含歷史版本、回收桶）打包成一個 zip
- 「匯入」：可以匯入 zip、`.txt`、`.hcke`；同名但內容不同會自動改名，不會蓋掉
- 加密筆記在 zip 裡仍然是加密的，換機後用原本的密碼開啟

## 筆記存在哪裡

所有筆記都在手機的 **`Documents/SafeNote/`** 資料夾，用手機內建的檔案總管就看得到：

| 檔案 | 內容 |
|---|---|
| `標題.txt` | 一般筆記，純文字，電腦也能直接開 |
| `標題.hcke` | 加密筆記，只有亂碼 |
| `.backup/` | 歷史版本 |
| `.trash/` | 回收桶 |

- **解除安裝 App 不會刪除筆記**，重新安裝後會自動讀回來
- 換手機時，可以用「匯出全部」，也可以直接把整個 `Documents/SafeNote` 資料夾複製到新手機
- 從舊版（v0.3.0 以前）更新上來時，App 會自動把原本存在 App 內部的筆記搬到這裡

## 請先知道的事

- **忘記密碼就救不回來**。沒有後門，我們也無法幫你解開
- **標題不會加密**（標題就是檔名），敏感內容請寫在內文
- 一般筆記（`.txt`）放在公開資料夾，其他有檔案權限的 App 也讀得到；重要內容請設定密碼
- 加密方式：AES-256-GCM，密碼經 PBKDF2-HMAC-SHA256（21 萬次）轉成金鑰

## 版本紀錄

- 各版本改了什麼：[CHANGELOG.md](CHANGELOG.md)
- 開發過程、遇到的問題和原因：[DEVLOG.md](DEVLOG.md)

---

## 給開發者

### 自動建置

- 每次推送到 `main`，GitHub Actions 會自動建置 APK，可在 Actions 頁面該次紀錄最下方的 Artifacts 下載（需登入）
- **發布正式版**：在 GitHub 網頁的 Releases → 建立新版本，標籤填 `v0.5.0` 這種格式（`v` 大小寫皆可），發布後幾分鐘 APK 會自動出現在該版本底下
- 已經建立的版本如果沒有 APK：到 Actions → Build APK → Run workflow，在 `release_tag` 填該版本的標籤名稱，執行後會補上傳

### 簽章金鑰

APK 必須每次都用同一把金鑰簽章，手機才能直接覆蓋更新。金鑰存放在 GitHub 專案的 Settings → Secrets and variables → Actions：

| Secret 名稱 | 內容 |
|---|---|
| `KEYSTORE_BASE64` | 金鑰檔 `release.jks` 轉成 base64 的內容 |
| `SIGNING_STORE_PASSWORD` | 金鑰庫密碼 |
| `SIGNING_KEY_ALIAS` | `safenote` |
| `SIGNING_KEY_PASSWORD` | 金鑰密碼 |

`release.jks` 請自己妥善備份，**不要**放進專案（`.gitignore` 已排除）。弄丟的話，之後的新版就無法覆蓋安裝舊版。

產生新金鑰（只有第一次需要）：

```bash
keytool -genkeypair -v -keystore release.jks -alias safenote \
  -keyalg RSA -keysize 4096 -validity 36500
base64 -w0 release.jks > release.jks.b64     # macOS 用: base64 -i release.jks
```

### 程式結構

```
app/src/main/java/io/github/safenote/
├── MainActivity.kt          啟動、檔案權限、畫面切換
├── data/
│   ├── NoteCrypto.kt        加密與解密
│   ├── NoteRepository.kt    讀寫筆記、歷史版本、回收桶、匯入匯出、舊資料搬家
│   ├── TextSearch.kt        搜尋（簡繁互通、不分大小寫）
│   └── HanziTable.kt        繁簡單字對照表
└── ui/                      主頁、編輯頁、回收桶、對話框
```

技術：Kotlin + Jetpack Compose，支援 Android 8.0 以上。

### 致謝

簡繁對照表取自 [OpenCC](https://github.com/BYVoid/OpenCC) 的字典（Apache License 2.0）。
