package com.audiototext.clovanote;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

/**
 * Main application for Clova Note transcription
 */
public class ClovaNoteApp {
    private static final Logger logger = LoggerFactory.getLogger(ClovaNoteApp.class);

    private static final String CONFIG_FILE = "config.properties";
    private static final String DEFAULT_LANGUAGE = "Kor";
    private static final String DEFAULT_OUTPUT_DIR = "Text";

    public static void main(String[] args) {
        if (args.length == 0) {
            printUsage();
            System.exit(1);
        }

        try {
            // Load configuration
            Properties config = loadConfig();
            String secretKey = config.getProperty("clova.secret.key");
            String invokeUrl = config.getProperty("clova.invoke.url");

            if (secretKey == null || secretKey.trim().isEmpty()) {
                logger.error("Secret Key not found in config.properties");
                logger.error("Please set 'clova.secret.key' in config.properties");
                logger.error("Get your credentials from: https://console.ncloud.com/ai-application-service/clova-speech");
                System.exit(1);
            }

            if (invokeUrl == null || invokeUrl.trim().isEmpty()) {
                logger.error("Invoke URL not found in config.properties");
                logger.error("Please set 'clova.invoke.url' in config.properties");
                logger.error("Get your credentials from: https://console.ncloud.com/ai-application-service/clova-speech");
                System.exit(1);
            }

            // Initialize client
            ClovaNoteClient client = new ClovaNoteClient(secretKey, invokeUrl);

            String language = config.getProperty("clova.language", DEFAULT_LANGUAGE);
            String outputDir = config.getProperty("output.directory", DEFAULT_OUTPUT_DIR);

            // Check if Object Storage mode is enabled
            boolean useObjectStorage = Boolean.parseBoolean(config.getProperty("use.object.storage", "false"));
            ObjectStorageClient storageClient = null;

            if (useObjectStorage) {
                logger.info("Object Storage mode enabled");
                String storageEndpoint = config.getProperty("storage.endpoint");
                String storageRegion = config.getProperty("storage.region");
                String storageAccessKey = config.getProperty("storage.access.key");
                String storageSecretKey = config.getProperty("storage.secret.key");
                String bucketName = config.getProperty("storage.bucket.name");

                if (storageEndpoint == null || storageRegion == null || storageAccessKey == null ||
                    storageSecretKey == null || bucketName == null) {
                    logger.error("Object Storage configuration incomplete");
                    logger.error("Required: storage.endpoint, storage.region, storage.access.key, storage.secret.key, storage.bucket.name");
                    System.exit(1);
                }

                storageClient = new ObjectStorageClient(storageEndpoint, storageRegion,
                        storageAccessKey, storageSecretKey, bucketName);
            } else {
                logger.info("Direct upload mode enabled");
            }

            // Get audio files to process
            String inputPath = args[0];
            File inputFile = new File(inputPath);

            if (!inputFile.exists()) {
                logger.error("Path not found: {}", inputPath);
                System.exit(1);
            }

            List<File> audioFiles = new ArrayList<>();

            if (inputFile.isDirectory()) {
                // Process all audio files in directory
                logger.info("Processing directory: {}", inputFile.getAbsolutePath());
                audioFiles = findAudioFiles(inputFile);
                if (audioFiles.isEmpty()) {
                    logger.warn("No audio files found in directory: {}", inputPath);
                    System.exit(0);
                }
                logger.info("Found {} audio file(s)", audioFiles.size());
            } else {
                // Process single file
                audioFiles.add(inputFile);
            }

            // Process each audio file
            int successCount = 0;
            int failCount = 0;

            for (int i = 0; i < audioFiles.size(); i++) {
                File audioFile = audioFiles.get(i);
                logger.info("\n[{}/{}] Processing: {}", i + 1, audioFiles.size(), audioFile.getName());

                try {
                    if (useObjectStorage && storageClient != null) {
                        processAudioFileWithObjectStorage(client, storageClient, audioFile, language, outputDir);
                    } else {
                        processAudioFile(client, audioFile, language, outputDir);
                    }
                    successCount++;
                } catch (Exception e) {
                    logger.error("Failed to process {}: {}", audioFile.getName(), e.getMessage());
                    failCount++;
                }
            }

            // Print summary
            System.out.println("\n=== Processing Summary ===");
            System.out.println("Total files: " + audioFiles.size());
            System.out.println("Success: " + successCount);
            System.out.println("Failed: " + failCount);
            System.out.println("Results saved to: " + outputDir);

        } catch (Exception e) {
            logger.error("Error during transcription", e);
            System.exit(1);
        }
    }

    /**
     * Process audio file using Object Storage method
     */
    private static void processAudioFileWithObjectStorage(ClovaNoteClient client, ObjectStorageClient storageClient,
                                                          File audioFile, String language, String outputDir) throws Exception {
        logger.info("Starting transcription for: {}", audioFile.getName());
        logger.info("Language: {}", language);

        // Upload file to Object Storage
        String objectKey = "audio/" + System.currentTimeMillis() + "_" + audioFile.getName();
        logger.info("Uploading to Object Storage: {}", objectKey);
        storageClient.uploadFile(audioFile, objectKey);

        try {
            // Convert language code (Kor -> ko-KR, etc.)
            String apiLanguage = convertLanguageCode(language);

            // Transcribe using Object Storage method
            String result = client.transcribeFromObjectStorage(objectKey, apiLanguage, true);

            // Extract text
            String transcribedText = client.extractText(result);
            logger.info("Transcription completed. Text length: {} characters", transcribedText.length());

            // Save result
            saveResult(audioFile.getName(), transcribedText, outputDir);
            logger.info("Result saved to {}", outputDir);

            // Print preview
            System.out.println("\n--- Preview ---");
            System.out.println(transcribedText.length() > 200 ?
                    transcribedText.substring(0, 200) + "..." : transcribedText);

        } finally {
            // Clean up: delete file from Object Storage
            try {
                storageClient.deleteFile(objectKey);
            } catch (Exception e) {
                logger.warn("Failed to delete temporary file from Object Storage: {}", objectKey);
            }
        }
    }

    /**
     * Convert language code format
     */
    private static String convertLanguageCode(String language) {
        switch (language.toLowerCase()) {
            case "kor": return "ko-KR";
            case "eng": return "en-US";
            case "jpn": return "ja-JP";
            case "chn": return "zh-CN";
            default: return language; // Return as-is if already in correct format
        }
    }

    /**
     * Process a single audio file
     */
    private static void processAudioFile(ClovaNoteClient client, File audioFile,
                                        String language, String outputDir) throws Exception {
        logger.info("Starting transcription for: {}", audioFile.getName());
        logger.info("Language: {}", language);

        // Transcribe file (synchronous)
        String result = client.transcribeAudioFile(audioFile, language);

        // Extract text
        String transcribedText = client.extractText(result);
        logger.info("Transcription completed. Text length: {} characters", transcribedText.length());

        // Save result
        saveResult(audioFile.getName(), transcribedText, outputDir);
        logger.info("Result saved to {}", outputDir);

        // Print preview
        System.out.println("\n--- Preview ---");
        System.out.println(transcribedText.length() > 200 ?
                transcribedText.substring(0, 200) + "..." : transcribedText);
    }

    /**
     * Find all audio files in a directory
     */
    private static List<File> findAudioFiles(File directory) {
        List<File> audioFiles = new ArrayList<>();
        List<String> audioExtensions = Arrays.asList(".mp3", ".wav", ".m4a", ".flac", ".ogg", ".aac", ".wma", ".mp4");

        File[] files = directory.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isFile()) {
                    String fileName = file.getName().toLowerCase();
                    for (String ext : audioExtensions) {
                        if (fileName.endsWith(ext)) {
                            audioFiles.add(file);
                            break;
                        }
                    }
                }
            }
        }

        return audioFiles;
    }

    /**
     * Load configuration from config.properties
     */
    private static Properties loadConfig() throws IOException {
        Properties properties = new Properties();
        File configFile = new File(CONFIG_FILE);

        if (configFile.exists()) {
            try (InputStream input = Files.newInputStream(configFile.toPath())) {
                properties.load(input);
                logger.info("Configuration loaded from {}", CONFIG_FILE);
            }
        } else {
            logger.warn("Configuration file not found: {}", CONFIG_FILE);
            logger.warn("Please create config.properties with your API credentials");
        }

        return properties;
    }

    /**
     * Save transcription result to file
     */
    private static void saveResult(String audioFileName, String text, String outputDir) throws IOException {
        // Create output directory if not exists
        Path outputPath = Paths.get(outputDir);
        if (!Files.exists(outputPath)) {
            Files.createDirectories(outputPath);
        }

        // Generate output filename
        String baseName = audioFileName.replaceFirst("[.][^.]+$", "");
        String outputFileName = baseName + "_transcript.txt";
        File outputFile = new File(outputDir, outputFileName);

        // Write to file
        try (FileWriter writer = new FileWriter(outputFile)) {
            writer.write(text);
        }

        logger.info("Transcription saved to: {}", outputFile.getPath());
    }

    /**
     * Print usage information
     */
    private static void printUsage() {
        System.out.println("Clova Note Audio Transcription");
        System.out.println();
        System.out.println("Usage:");
        System.out.println("  java -jar clova-note-client.jar <audio-file-or-directory>");
        System.out.println();
        System.out.println("Examples:");
        System.out.println("  # Process a single file");
        System.out.println("  java -jar clova-note-client.jar Audio/sample.mp3");
        System.out.println();
        System.out.println("  # Process all audio files in a directory");
        System.out.println("  java -jar clova-note-client.jar Audio");
        System.out.println();
        System.out.println("Supported formats: MP3, WAV, M4A, FLAC, OGG, AAC, WMA, MP4");
        System.out.println();
        System.out.println("Configuration:");
        System.out.println("  Create config.properties file with:");
        System.out.println("    clova.secret.key=YOUR_SECRET_KEY");
        System.out.println("    clova.invoke.url=YOUR_INVOKE_URL");
        System.out.println("    clova.language=Kor");
        System.out.println("    output.directory=Text");
        System.out.println();
        System.out.println("  Get your credentials from:");
        System.out.println("    1. Go to https://console.ncloud.com/ai-application-service/clova-speech");
        System.out.println("    2. Create or select a domain (단문 인식 recommended)");
        System.out.println("    3. Go to Settings (설정) tab");
        System.out.println("    4. Copy Secret Key and Invoke URL");
        System.out.println();
        System.out.println("  Note: gRPC URL is for real-time streaming (not used by this client)");
    }
}
