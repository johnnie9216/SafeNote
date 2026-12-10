# 安全記事本 SafeNote

仿照已停止維護的「HCK 記事本」所做的 Android 記事本，並修正它的加密漏洞：
**加密筆記在硬碟上永遠是密文**，用檔案總管、電腦、其他編輯器打開都只會看到亂碼。

## 功能（v0.1）

- 筆記存成一般 `.txt`，通用性高，電腦也能直接開
- 主頁依修改日期排序（可切換成依標題），搜尋標題與內文
- 編輯頁查找（類似 Ctrl+F），標示所有結果並可上下跳
- 搜尋簡繁互通（找「记事」也會找到「記事」），簡繁對照表來自 [OpenCC](https://github.com/BYVoid/OpenCC)（Apache 2.0）
- 自動儲存：按返回、切換 App、關閉螢幕時都會存
- 復原（Undo）、唯讀模式、不儲存離開
- 自動保留最近 10 個舊版本（歷史版本）
- 回收桶：刪除的筆記可以還原
- **密碼加密**：AES-256-GCM + PBKDF2-HMAC-SHA256（210,000 次）
  - 加密檔副檔名 `.hcke`
  - 從一般筆記轉成加密時，會清掉該筆記的明文備份

## 安全性說明（請一定要看）

- 忘記密碼 **無法救回**，沒有後門。
- **標題（檔名）不加密**，敏感資訊請寫在內文。
- 檔案位置：`Android/data/io.github.safenote/files/notes/`。
  Android 11 以上手機內建檔案總管通常看不到 `Android/data`，可用 USB 連電腦查看。
- 解除安裝 App 時，這個資料夾會被系統刪除 → 解除安裝或換機前請先用「匯出全部」備份。

## 下載安裝

1. 到本專案的 **Releases** 頁面下載最新的 `SafeNote-vX.Y.Z.apk`
2. 手機上允許「安裝未知來源應用程式」後安裝

## 自己建置 / 發佈新版本

每次 push 到 `main`，GitHub Actions 會自動建置 APK（在 Actions 頁面的 Artifacts 下載）。
推送 `v` 開頭的 tag 會自動建立 Release：

```bash
git tag v0.1.0
git push origin v0.1.0
```

### 設定正式簽章金鑰（強烈建議，只要做一次）

沒設定的話每次建置的簽章都不同，手機上無法「覆蓋更新」，只能先解除安裝（**會刪掉筆記**）。

```bash
keytool -genkeypair -v -keystore release.jks -alias safenote \
  -keyalg RSA -keysize 4096 -validity 36500
base64 -w0 release.jks > release.jks.b64     # macOS 用: base64 -i release.jks
```

到 GitHub 專案 → Settings → Secrets and variables → Actions，新增：

| Secret 名稱 | 內容 |
|---|---|
| `KEYSTORE_BASE64` | `release.jks.b64` 的全部內容 |
| `SIGNING_STORE_PASSWORD` | keystore 密碼 |
| `SIGNING_KEY_ALIAS` | `safenote` |
| `SIGNING_KEY_PASSWORD` | key 密碼 |

`release.jks` 自己妥善備份，**不要** commit 進 repo（`.gitignore` 已排除）。

## 專案結構

```
app/src/main/java/io/github/safenote/
├── MainActivity.kt          畫面切換
├── data/NoteCrypto.kt       加解密
├── data/NoteRepository.kt   檔案讀寫、備份、回收桶
└── ui/                      列表、編輯頁、回收桶、對話框
```

開發過程記錄在 [DEVLOG.md](DEVLOG.md)，版本變更在 [CHANGELOG.md](CHANGELOG.md)。
