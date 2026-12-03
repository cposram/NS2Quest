# ⚔️ NS2 勇者英語試煉 (NS2Quest v3.0 — 全能混合題庫版)

專為 **TCL 65P735 (Android TV / Google TV)** 設計的累積制英語闖關解鎖器，支援 **GitHub 雲端題庫熱更新** 與 **iOS / 網頁隨身練習版**。

## 🎯 四大混合實戰題型（共 170 題）
1. **📝 情境句子克漏字 (`cloze`，72 題)**：將單字放入生活與遊戲短句中填空，**答對後電視會自動朗讀整句英文**，強化語感與文法搭配。
2. **🎧 聽力直覺反應 (`listening`，25 題)**：畫面不顯示題目文字，電視自動說出英文問句或指令（如 *"How's the weather today?"*），孩子聽懂後選出最自然的英文回應（如 *"It's sunny outside!"*）。
3. **🔤 自然發音辨字 (`phonics`，25 題)**：針對容易混淆的長短母音與子音組（如 `ship / sheep / shop`、`light / right / night`），透過聽音直接分辨正確拼字。
4. **✨ 核心字彙挑戰 (`normal`，48 題)**：經典字義速配，維持快節奏衝刺。

## ☁️ 日常新增題目格式 (`questions.json`)
```json
{
  "category": "聽力直覺反應",
  "meaning": "🎧 聽懂英文問題，選出最合理的回答！",
  "word": "It's sunny outside!",
  "distractors": ["I'm ten years old.", "It's under the bed."],
  "mode": "listening",
  "speechPrompt": "How's the weather today?",
  "fullSentence": "It's sunny outside!"
}
```
