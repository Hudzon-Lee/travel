# AI Diary n8n Workflow Contract

Backend endpoint:

```text
POST /api/diaries/ai-generate
```

Backend calls the local n8n webhook configured by `N8N_AI_DIARY_WEBHOOK_URL`.

Default local value:

```env
N8N_AI_DIARY_WEBHOOK_URL=http://127.0.0.1:5678/webhook/ai-diary
```

## Local Node.js Setup

From `backend/n8n`:

```powershell
npm install
npm run import:ai-diary
npm run dev
```

Then open `http://localhost:5678`, activate the imported workflow, and keep n8n running.

## Webhook Input

```json
{
  "topic": "北京胡同半日游",
  "targetAudience": "第一次来北京的大学生",
  "tone": "小红书种草",
  "publishScenario": "小红书",
  "imageCount": 3,
  "copyModel": "deepseek",
  "imageModel": "qwen-image",
  "schemaHint": "Return JSON only..."
}
```

## Implemented n8n Steps

The importable workflow is at `backend/n8n/workflows/ai-diary.workflow.json`.

1. Webhook node receives the backend request at `/webhook/ai-diary`.
2. Code node calls DeepSeek chat completions for structured copy.
3. Code node calls DashScope/Qwen image generation for the cover and paragraph images.
4. Webhook returns the Code node's final JSON below.

## Required Response Shape

```json
{
  "title": "胡同里的半日慢旅行",
  "summary": "适合第一次来北京的轻量路线...",
  "tags": ["北京", "胡同", "Citywalk"],
  "coverImagePrompt": "真实摄影风格，北京胡同午后光影...",
  "coverImageUrl": "https://example.com/cover.png",
  "paragraphs": [
    {
      "heading": "从一杯豆汁开始",
      "text": "早晨先从老街小店进入节奏...",
      "imagePrompt": "真实摄影风格，胡同早餐店...",
      "imageUrl": "https://example.com/paragraph-1.png"
    }
  ]
}
```

The backend also accepts common snake_case aliases such as `cover_image_prompt`, `cover_image_url`, `image_prompt`, and `image_url`.
