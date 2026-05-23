package com.audiototext.clovanote;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Naver Clova Speech API Client
 *
 * API Documentation: https://api.ncloud-docs.com/docs/ai-application-service-clovaspeech
 */
public class ClovaNoteClient {
    private static final Logger logger = LoggerFactory.getLogger(ClovaNoteClient.class);

    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String secretKey;
    private final String invokeUrl;

    /**
     * Constructor
     *
     * @param secretKey Secret Key from Naver Cloud Platform CLOVA Speech Application
     * @param invokeUrl Invoke URL from CLOVA Speech domain settings
     */
    public ClovaNoteClient(String secretKey, String invokeUrl) {
        this.secretKey = secretKey;
        this.invokeUrl = invokeUrl;
        this.objectMapper = new ObjectMapper();
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .writeTimeout(300, TimeUnit.SECONDS)
                .readTimeout(300, TimeUnit.SECONDS)
                .build();
    }

    /**
     * Transcribe audio file using Clova Speech Recognition API
     *
     * @param audioFile Audio file to transcribe
     * @param language Language code (Kor, Jpn, Eng, Chn)
     * @return Transcription result as JSON string
     * @throws IOException if transcription fails
     */
    public String transcribeAudioFile(File audioFile, String language) throws IOException {
        if (!audioFile.exists()) {
            throw new IllegalArgumentException("Audio file does not exist: " + audioFile.getPath());
        }

        logger.info("Transcribing audio file: {} (size: {} bytes)", audioFile.getName(), audioFile.length());

        // Use application/octet-stream for binary audio data
        MediaType mediaType = MediaType.parse("application/octet-stream");
        RequestBody fileBody = RequestBody.create(audioFile, mediaType);

        // Build URL with proper endpoint and query parameters
        // For long sentence domains (external/v1), we need to append /recognizer/upload
        String apiUrl = invokeUrl;
        if (invokeUrl.contains("/external/v1/")) {
            // Long sentence recognition - use upload endpoint
            apiUrl = invokeUrl + "/recognizer/upload";
        }
        // Otherwise assume it's already a complete URL (e.g., recog/v1/stt)

        String urlWithParams = apiUrl + "?lang=" + language;

        logger.info("Request URL: {}", urlWithParams);
        logger.debug("Content-Type: {}", mediaType);

        Request request = new Request.Builder()
                .url(urlWithParams)
                .header("X-CLOVASPEECH-API-KEY", secretKey)
                .header("Content-Type", "application/octet-stream")
                .post(fileBody)
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                String errorBody = response.body() != null ? response.body().string() : "No error body";
                logger.error("Transcription failed: {} - {}", response.code(), errorBody);
                throw new IOException("Transcription failed: HTTP " + response.code() + " - " + errorBody);
            }

            String responseBody = response.body().string();
            logger.debug("Transcription response: {}", responseBody);
            logger.info("Transcription successful");

            return responseBody;
        }
    }


    /**
     * Transcribe audio file using Object Storage method (for long sentence recognition)
     *
     * @param objectKey Object key (file path in Object Storage bucket)
     * @param language Language code (ko-KR, en-US, ja-JP, zh-CN)
     * @param sync Whether to wait for completion (true) or use async (false)
     * @return Transcription result as JSON string
     * @throws IOException if transcription fails
     */
    public String transcribeFromObjectStorage(String objectKey, String language, boolean sync) throws IOException {
        logger.info("Transcribing from Object Storage: {}", objectKey);

        // Build request body
        ObjectNode requestRoot = objectMapper.createObjectNode();
        requestRoot.put("dataKey", objectKey);
        requestRoot.put("language", language);
        requestRoot.put("completion", sync ? "sync" : "async");

        // Enable Speaker Diarization
        ObjectNode diarizationNode = requestRoot.putObject("diarization");
        diarizationNode.put("enable", true);

        String requestBody = objectMapper.writeValueAsString(requestRoot);

        logger.debug("Request body: {}", requestBody);

        String apiUrl = invokeUrl + "/recognizer/object-storage";

        Request request = new Request.Builder()
                .url(apiUrl)
                .header("X-CLOVASPEECH-API-KEY", secretKey)
                .header("Content-Type", "application/json")
                .post(RequestBody.create(requestBody, MediaType.parse("application/json")))
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                String errorBody = response.body() != null ? response.body().string() : "No error body";
                logger.error("Transcription failed: {} - {}", response.code(), errorBody);
                throw new IOException("Transcription failed: HTTP " + response.code() + " - " + errorBody);
            }

            String responseBody = response.body().string();
            logger.debug("Transcription response: {}", responseBody);
            logger.info("Transcription successful");

            return responseBody;
        }
    }

    /**
     * Extract text from CSR API transcription result
     *
     * @param resultJson JSON result from transcribeAudioFile
     * @return Transcribed text
     * @throws IOException if parsing fails
     */
    public String extractText(String resultJson) throws IOException {
        JsonNode jsonNode = objectMapper.readTree(resultJson);

        // Debug: Print full JSON response
        logger.debug("=== Full API Response ===");
        logger.debug(objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(jsonNode));

        // Check for segments (Diarization result)
        if (jsonNode.has("segments")) {
            StringBuilder sb = new StringBuilder();
            JsonNode segments = jsonNode.get("segments");
            String currentSpeaker = null;
            
            for (JsonNode segment : segments) {
                // Try to get speaker label from "speaker.label" or "speaker.name"
                String speaker = "Unknown";
                JsonNode speakerNode = segment.path("speaker");
                if (speakerNode.has("label")) {
                    speaker = speakerNode.get("label").asText();
                } else if (speakerNode.has("name")) {
                    speaker = speakerNode.get("name").asText();
                }
                
                String text = segment.path("text").asText();
                
                if (currentSpeaker == null || !speaker.equals(currentSpeaker)) {
                    if (sb.length() > 0) {
                        sb.append("\n\n");
                    }
                    sb.append("[Speaker ").append(speaker).append("] ").append(text);
                    currentSpeaker = speaker;
                } else {
                    sb.append(" ").append(text);
                }
            }
            
            String result = sb.toString().trim();
            if (!result.isEmpty()) {
                logger.info("Extracted text with speaker diarization. Length: {}", result.length());
                return result;
            }
        }

        if (!jsonNode.has("text")) {
            logger.warn("No 'text' field in API response");
            return "";
        }

        String text = jsonNode.get("text").asText();
        logger.info("Extracted text length: {} characters", text.length());

        return text;
    }

    /**
     * Determine media type from file extension
     */
    private String getMediaType(String filename) {
        String lowerCaseFilename = filename.toLowerCase();
        if (lowerCaseFilename.endsWith(".mp3")) return "audio/mpeg";
        if (lowerCaseFilename.endsWith(".wav")) return "audio/wav";
        if (lowerCaseFilename.endsWith(".m4a")) return "audio/mp4";
        if (lowerCaseFilename.endsWith(".flac")) return "audio/flac";
        if (lowerCaseFilename.endsWith(".ogg")) return "audio/ogg";
        return "application/octet-stream";
    }
}
