# 開發日誌

> 每次開發後新增一則，最新的放最上面。建議格式：日期 / 目標 / 做了什麼 / 遇到的問題 / 下一步。

## 2026-09-25 — v0.2.0 匯入匯出與換機

**目標**：可以備份、換機時把所有筆記打包帶走。

**做了什麼**
- 移除加密筆記的禁止截圖功能（使用上不需要）
- 使用 Android 的 Storage Access Framework（系統檔案選擇器）匯入匯出
  - 不需要任何儲存權限，也解決了 Android 11+ 看不到 `Android/data` 的問題
- zip 結構：`notes/`、`backup/`、`trash/` 三個資料夾 + `SAFENOTE_BACKUP` 標記檔
- 加密筆記原樣（密文）放進 zip，匯出過程不需要輸入密碼，也不會洩漏內容
- 匯入時以檔案內容判斷是否為加密檔，即使檔名被改成 `.bin` 也認得
- 匯入時只取 zip 內的檔名、忽略路徑，避免惡意 zip 把檔案寫到其他位置（zip slip）

- 修正 CI：移除 `android-actions/setup-android`（它會嘗試安裝已不存在的 `tools` 套件而失敗），改用主機內建的 Android SDK
- 修正編譯錯誤：EditorScreen.kt 選單「刪除」一行在加入匯出功能時被誤改成 `EditorDialog.Delete, ExportPlain`
- 修正編譯錯誤：EditorScreen.kt 缺少匯出用的 `exportTxt` / `exportEnc` 與相關 import（前次修改未正確套用）
- 用 Kotlin 編譯器實際跑過資料層測試：加解密、錯誤密碼、匯出 zip、匯入、重複匯入略過、歷史版本匯入皆正常
- 加入 Gradle wrapper（8.9），讓 Android Studio 可直接開啟專案、在本機建置測試 APK

**待辦更新**
- [x] 匯出/匯入（換機備份）

## 2026-09-24 — v0.1.0 專案建立

**目標**：做一個取代 HCK 記事本的 App，並修正它「加密只在 App 內有效、檔案在資料夾中是明文」的問題。

**技術選擇**
- Kotlin + Jetpack Compose，minSdk 26（Android 8.0）
- 不用資料庫，直接存 `.txt`，保留 HCK「檔案通用」的優點
- 加密：AES-256-GCM，金鑰由 PBKDF2-HMAC-SHA256（210k 次）從密碼推導
  - 開啟筆記時推導一次金鑰，之後存檔只做 AES，避免每次存檔卡頓
  - 每次存檔用新的隨機 IV
- 用 GitHub Actions 建置，不需要在本機安裝 Android Studio 也能產生 APK

**已知限制 / 待辦**
- [ ] 標題（檔名）不加密
- [ ] 改標題後，舊標題的歷史版本不會跟著改名
- [ ] 尚未支援資料夾分類
- [ ] 尚未支援用本 App 開啟外部 .txt
- [ ] 設定頁：字體大小、編輯頁顏色
