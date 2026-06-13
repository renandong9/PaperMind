package com.papermind.storage;

import com.papermind.common.exception.BusinessException;
import com.papermind.config.MinIOConfig;
import io.minio.BucketExistsArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.http.Method;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.concurrent.TimeUnit;

@Service
public class MinioStorageService {

    private static final int DEFAULT_PRESIGNED_URL_EXPIRY_HOURS = 1;

    private final MinioClient minioClient;
    private final MinIOConfig minIOConfig;

    public MinioStorageService(MinioClient minioClient, MinIOConfig minIOConfig) {
        this.minioClient = minioClient;
        this.minIOConfig = minIOConfig;
    }

    public void upload(
            String objectName,
            InputStream inputStream,
            long objectSize,
            String contentType
    ) {
        try {
            ensureBucketExists();
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(minIOConfig.getBucketName())
                            .object(objectName)
                            .stream(inputStream, objectSize, -1)
                            .contentType(contentType)
                            .build()
            );
        } catch (Exception exception) {
            throw storageException("Failed to upload object: " + objectName, exception);
        }
    }

    public String createDownloadUrl(String objectName) {
        try {
            return minioClient.getPresignedObjectUrl(
                    GetPresignedObjectUrlArgs.builder()
                            .method(Method.GET)
                            .bucket(minIOConfig.getBucketName())
                            .object(objectName)
                            .expiry(DEFAULT_PRESIGNED_URL_EXPIRY_HOURS, TimeUnit.HOURS)
                            .build()
            );
        } catch (Exception exception) {
            throw storageException("Failed to create download URL: " + objectName, exception);
        }
    }

    public String getObjectUrl(String objectName) {
        return String.format(
                "%s/%s/%s",
                minIOConfig.getEndpoint().replaceAll("/+$", ""),
                minIOConfig.getBucketName(),
                objectName
        );
    }

    public void delete(String objectName) {
        try {
            minioClient.removeObject(
                    RemoveObjectArgs.builder()
                            .bucket(minIOConfig.getBucketName())
                            .object(objectName)
                            .build()
            );
        } catch (Exception exception) {
            throw storageException("Failed to delete object: " + objectName, exception);
        }
    }

    private void ensureBucketExists() throws Exception {
        boolean exists = minioClient.bucketExists(
                BucketExistsArgs.builder()
                        .bucket(minIOConfig.getBucketName())
                        .build()
        );
        if (!exists) {
            minioClient.makeBucket(
                    MakeBucketArgs.builder()
                            .bucket(minIOConfig.getBucketName())
                            .build()
            );
        }
    }

    private BusinessException storageException(String message, Exception cause) {
        return new BusinessException(
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                message,
                cause
        );
    }
}
