package com.tour.backend.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tour.backend.model.AiDiaryDraft;
import com.tour.backend.model.AiDiaryGenerateRequest;
import com.tour.backend.model.AiDiaryParagraph;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AiDiaryService {

    private static final String SCHEMA_HINT = """
            Return JSON only:
            {
              "title": "string",
              "summary": "string",
              "tags": ["string"],
              "coverImagePrompt": "string",
              "coverImageUrl": "string",
              "paragraphs": [
                {"heading": "string", "text": "string", "imagePrompt": "string", "imageUrl": "string"}
              ]
            }
            Requirements:
            - Always create one cover image and fill coverImageUrl.
            - The cover can be a text-only poster. Its visible words should summarize the diary.
            - Each paragraph should be independently editable and may have its own imagePrompt/imageUrl.
            """;

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;

    @Value("${app.ai.diary.n8n-webhook-url:}")
    private String n8nWebhookUrl;

    @Value("${app.ai.diary.n8n-auth-token:}")
    private String n8nAuthToken;

    @Value("${app.ai.diary.deepseek-api-key:}")
    private String deepseekApiKey;

    @Value("${app.ai.diary.dashscope-api-key:}")
    private String dashscopeApiKey;

    public AiDiaryService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public AiDiaryDraft generate(AiDiaryGenerateRequest request) {
        if (n8nWebhookUrl == null || n8nWebhookUrl.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "请先在 backend/.env 中配置 N8N_AI_DIARY_WEBHOOK_URL");
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("topic", request.topic());
        payload.put("targetAudience", request.targetAudience());
        payload.put("tone", request.tone());
        payload.put("publishScenario", request.publishScenario());
        payload.put("imageCount", request.imageCount());
        payload.put("copyModel", "deepseek");
        payload.put("imageModel", "qwen-image");
        payload.put("deepseekApiKey", deepseekApiKey);
        payload.put("dashscopeApiKey", dashscopeApiKey);
        payload.put("deepseekModel", "deepseek-chat");
        payload.put("qwenImageModel", "qwen-image");
        payload.put("qwenImageSize", "1024*1024");
        payload.put("schemaHint", SCHEMA_HINT);

        try {
            HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(n8nWebhookUrl))
                    .version(HttpClient.Version.HTTP_1_1)
                    .timeout(Duration.ofMinutes(4))
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)));
            if (n8nAuthToken != null && !n8nAuthToken.isBlank()) {
                requestBuilder.header("Authorization", "Bearer " + n8nAuthToken);
            }

            HttpResponse<String> response = httpClient.send(requestBuilder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "n8n 工作流返回错误：" + response.statusCode() + " " + response.body()
                );
            }

            return parseDraft(normalize(objectMapper.readTree(response.body())));
        } catch (ResponseStatusException error) {
            throw error;
        } catch (Exception error) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AI 日记工作流调用失败：" + error.getMessage(), error);
        }
    }

    private JsonNode normalize(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "n8n 工作流没有返回内容");
        }
        if (node.isArray() && !node.isEmpty()) {
            return normalize(node.get(0));
        }
        for (String key : List.of("json", "data", "result", "draft", "output")) {
            JsonNode child = node.path(key);
            if (!child.isMissingNode() && !child.isNull()) {
                return normalizeMaybeJsonString(child);
            }
        }
        return normalizeMaybeJsonString(node);
    }

    private JsonNode normalizeMaybeJsonString(JsonNode node) {
        if (!node.isTextual()) {
            return node;
        }
        String text = node.asText("").trim();
        if (!text.startsWith("{") && !text.startsWith("[")) {
            return node;
        }
        try {
            return normalize(objectMapper.readTree(text));
        } catch (JsonProcessingException ignored) {
            return node;
        }
    }

    private AiDiaryDraft parseDraft(JsonNode root) {
        if (root == null || !root.isObject()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "n8n 工作流返回格式不是结构化日记 JSON");
        }

        List<AiDiaryParagraph> paragraphs = parseParagraphs(first(root, "paragraphs", "body", "sections"));
        String content = text(root, "content", "正文");
        if (content.isBlank()) {
            content = buildContent(text(root, "summary", "摘要"), paragraphs);
        }

        return new AiDiaryDraft(
                text(root, "title", "标题"),
                text(root, "summary", "摘要"),
                parseTags(first(root, "tags", "标签")),
                text(root, "coverImagePrompt", "cover_image_prompt", "coverPrompt", "封面图提示词"),
                text(root, "coverImageUrl", "cover_image_url", "coverUrl", "cover", "封面图"),
                paragraphs,
                content
        );
    }

    private List<AiDiaryParagraph> parseParagraphs(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        List<AiDiaryParagraph> paragraphs = new ArrayList<>();
        for (JsonNode item : node) {
            paragraphs.add(new AiDiaryParagraph(
                    text(item, "heading", "title", "小标题"),
                    text(item, "text", "content", "正文"),
                    text(item, "imagePrompt", "image_prompt", "prompt", "配图提示词"),
                    text(item, "imageUrl", "image_url", "image", "url", "配图")
            ));
        }
        return paragraphs;
    }

    private List<String> parseTags(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return List.of();
        }
        List<String> tags = new ArrayList<>();
        if (node.isArray()) {
            for (JsonNode item : node) {
                String value = item.asText("").trim();
                if (!value.isBlank()) tags.add(value);
            }
            return tags;
        }
        for (String value : node.asText("").split("[,，、\\s]+")) {
            if (!value.isBlank()) tags.add(value.trim());
        }
        return tags;
    }

    private String buildContent(String summary, List<AiDiaryParagraph> paragraphs) {
        StringBuilder builder = new StringBuilder();
        if (summary != null && !summary.isBlank()) {
            builder.append(summary.trim()).append("\n\n");
        }
        for (AiDiaryParagraph paragraph : paragraphs) {
            if (paragraph.heading() != null && !paragraph.heading().isBlank()) {
                builder.append(paragraph.heading().trim()).append("\n");
            }
            if (paragraph.text() != null && !paragraph.text().isBlank()) {
                builder.append(paragraph.text().trim()).append("\n\n");
            }
        }
        return builder.toString().trim();
    }

    private JsonNode first(JsonNode node, String... keys) {
        for (String key : keys) {
            JsonNode value = node.path(key);
            if (!value.isMissingNode() && !value.isNull()) {
                return value;
            }
        }
        return null;
    }

    private String text(JsonNode node, String... keys) {
        JsonNode value = first(node, keys);
        return value == null ? "" : value.asText("").trim();
    }
}
