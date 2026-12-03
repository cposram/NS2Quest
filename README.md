# ⚔️ NS2 勇者英語試煉 (NS2Quest for TCL Google TV)

專為 **TCL 65P735 (Android TV / Google TV)** 設計的累積制英語闖關解鎖器，支援 **GitHub 雲端題庫熱更新** 與 **iOS / 網頁隨身練習版**。

孩子透過電視遙控器破關答對單字累積遊玩時間（每題 2 分鐘，最高 20 題＝40 分鐘），按下「結算」後系統自動外加 3 分鐘連線緩衝並切換訊號源至 **HDMI 1 (Nintendo Switch 2)**；遊玩時間過半自動語音提醒換人、剩餘 1 分鐘提醒存檔，時間到則自動將電視畫面強制拉回鎖定頁。

---

## ☁️ 日常維護：免重裝 APK，直接在 GitHub 網頁更新題庫！

安裝好雲端版 APK 後，**未來孩子程度提升、想新增單字或調整難度，完全不需要重新編譯或安裝 APK**：

1. 在 GitHub 儲存庫首頁點開根目錄的 **`questions.json`**。
2. 點擊右上角 **鉛筆圖示 (Edit this file)** 直接編輯內容。
3. 點擊綠色 **Commit changes** 存檔。
4. 電視下次開啟 App 時會**自動背景同步最新題庫**（或在電視右上角「⚙️ 家長選單（密碼 `924`）」點選 **「🔄 立即同步雲端題庫」** 立即生效）。

### `questions.json` 參數與題目格式說明

```json
{
  "minutesPerQuestion": 2,
  "maxQuestions": 20,
  "bufferMinutes": 3,
  "speechRate": 0.88,
  "questions": [
    {
      "category": "動詞",
      "meaning": "決定；下定決心",
      "word": "decide",
      "distractors": ["arrive", "borrow", "invite"],
      "mode": "normal"
    },
    {
      "category": "聽力挑戰",
      "meaning": "恐龍",
      "word": "dinosaur",
      "distractors": ["dragon", "dolphin", "diamond"],
      "mode": "listening"
    }
  ]
}
```

| 欄位名稱 | 說明 | 預設值 |
| :--- | :--- | :--- |
| `minutesPerQuestion` | 每答對 1 題獲得的遊玩分鐘數 | `2` |
| `maxQuestions` | 單輪最高可累積題數（`20` 題 × `2` 分鐘 ＝ `40` 分鐘） | `20` |
| `bufferMinutes` | 結算時額外贈送的隱藏連線緩衝分鐘數（不顯示在面板上） | `3` |
| `speechRate` | 英文發音語速（`0.75` 慢速 ～ `1.0` 標準母語語速） | `0.88` |
| `mode` | 填 `"normal"` 為看中文選英文；填 `"listening"` 為**純聽力盲測**（隱藏中文、自動播音） | `"normal"` |

---

## 🎮 遊戲化闖關特色

* **勇者階級與能量蓄力槽**：隨著答對題數增加，稱號會從「🌱 見習勇者」一路晉升至「🏆 傳說勇者」，能量條同步蓄力。
* **連勝 COMBO 與音效回饋**：連續答對觸發連勝火焰徽章與升級音效；答錯時觸發 1.5 秒冷卻並自動朗讀正確單字。
* **⚡ 錯題復仇戰（智慧加權）**：答錯的單字會自動記錄在本機，排入「錯題復仇戰」優先再次出現，直到答對一次才解除標記。
* **三層離線防呆**：有網路時優先抓 GitHub 最新題庫；斷網時自動讀取上次快取；即使編輯 JSON 不小心漏打逗號，App 也會安全退回內建保底題庫，絕不閃退。

---

## 📱 雙平台部署與安裝方式

### 1. Android TV (TCL 65P735) 下載與安裝
1. 程式碼上傳至 GitHub 後，前往儲存庫上方的 **「Actions」** 分頁，等待約 1 分鐘編譯完成。
2. 點進最新一筆工作流程，捲動至最下方 **「Artifacts」** 下載 **`NS2Quest-TV-APK`**，解壓縮取得 `app-debug.apk`。
3. 傳送至電視覆蓋安裝即可（首次安裝請務必開啟 **「顯示在其他應用程式上層」** 權限，時間到才能自動從 HDMI 1 彈回）。

### 2. iPhone / iPad 隨身練習版（選用）
1. 前往 GitHub 儲存庫的 **「Settings → Pages」**。
2. `Source` 選擇 `Deploy from a branch`，`Branch` 選 **`main`**、資料夾維持 **`/ (root)`** 並按 **Save**。
3. 約 1 分鐘後即可獲得專屬網址，在 iPad / iPhone Safari 開啟後點選 **「分享 → 加入主畫面」**，即可當作獨立 App 隨時預習同一套雲端單字庫。
