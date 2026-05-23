package com.audiototext.clovanote;

import com.amazonaws.auth.AWSStaticCredentialsProvider;
import com.amazonaws.auth.BasicAWSCredentials;
import com.amazonaws.client.builder.AwsClientBuilder;
import com.amazonaws.services.s3.AmazonS3;
import com.amazonaws.services.s3.AmazonS3ClientBuilder;
import com.amazonaws.services.s3.model.PutObjectRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;

/**
 * Naver Cloud Object Storage Client
 */
public class ObjectStorageClient {
    private static final Logger logger = LoggerFactory.getLogger(ObjectStorageClient.class);

    private final AmazonS3 s3Client;
    private final String bucketName;

    /**
     * Constructor
     *
     * @param endpoint Object Storage endpoint (e.g., https://kr.object.ncloudstorage.com)
     * @param region Region (e.g., kr-standard)
     * @param accessKey Access Key
     * @param secretKey Secret Key
     * @param bucketName Bucket name
     */
    public ObjectStorageClient(String endpoint, String region, String accessKey, String secretKey, String bucketName) {
        BasicAWSCredentials credentials = new BasicAWSCredentials(accessKey, secretKey);

        this.s3Client = AmazonS3ClientBuilder.standard()
                .withEndpointConfiguration(new AwsClientBuilder.EndpointConfiguration(endpoint, region))
                .withCredentials(new AWSStaticCredentialsProvider(credentials))
                .build();

        this.bucketName = bucketName;

        logger.info("Object Storage client initialized - Bucket: {}", bucketName);
    }

    /**
     * Upload file to Object Storage
     *
     * @param file File to upload
     * @param objectKey Object key (file path in bucket)
     * @return Object key
     */
    public String uploadFile(File file, String objectKey) {
        try {
            logger.info("Uploading file to Object Storage: {} -> {}/{}", file.getName(), bucketName, objectKey);

            PutObjectRequest request = new PutObjectRequest(bucketName, objectKey, file);
            s3Client.putObject(request);

            logger.info("File uploaded successfully: {}", objectKey);
            return objectKey;
        } catch (Exception e) {
            logger.error("Failed to upload file to Object Storage", e);
            throw new RuntimeException("Object Storage upload failed: " + e.getMessage(), e);
        }
    }

    /**
     * Delete file from Object Storage
     *
     * @param objectKey Object key to delete
     */
    public void deleteFile(String objectKey) {
        try {
            logger.info("Deleting file from Object Storage: {}/{}", bucketName, objectKey);
            s3Client.deleteObject(bucketName, objectKey);
            logger.info("File deleted successfully: {}", objectKey);
        } catch (Exception e) {
            logger.warn("Failed to delete file from Object Storage: {}", objectKey, e);
        }
    }
}
