package com.sky.utils;

import com.aliyun.sdk.service.oss2.OSSClient;
import com.aliyun.sdk.service.oss2.OSSClientBuilder;
import com.aliyun.sdk.service.oss2.credentials.StaticCredentialsProvider;
import com.aliyun.sdk.service.oss2.models.PutObjectRequest;
import com.aliyun.sdk.service.oss2.models.PutObjectResult;
import com.aliyun.sdk.service.oss2.transport.BinaryData;
import com.sky.constant.MessageConstant;
import com.sky.exception.BaseException;
import com.sky.properties.AliOssProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;
import org.springframework.util.function.ThrowingSupplier;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Component
@RequiredArgsConstructor
@Slf4j
public class AliOssUtil {

    private final AliOssProperties properties;

    public String upload(ThrowingSupplier<byte[]> fileContent, String objectName) {
        String region = properties.getRegion();
        String bucket = properties.getBucketName();
        String endpoint = properties.getEndpoint();

        try {
            Assert.hasText(region, "缺少 OSS 地域配置");
            Assert.hasText(bucket, "缺少 OSS Bucket 名称");
            Assert.hasText(properties.getAccessKeyId(), "缺少 OSS AccessKey ID");
            Assert.hasText(properties.getAccessKeySecret(), "缺少 OSS AccessKey Secret");
            Assert.isTrue(!properties.isCname() || StringUtils.hasText(endpoint), "启用 OSS CNAME 时必须配置自定义域名");

            OSSClientBuilder builder = OSSClient.newBuilder()
                    .region(region)
                    .credentialsProvider(new StaticCredentialsProvider(
                            properties.getAccessKeyId(), properties.getAccessKeySecret()))
                    .useCName(properties.isCname());
            if (StringUtils.hasText(endpoint)) {
                endpoint = endpoint.contains("://") ? endpoint : "https://" + endpoint;
                builder.endpoint(endpoint);
            }

            byte[] bytes = fileContent.getWithException();
            try (OSSClient client = builder.build()) {
                PutObjectResult result = client.putObject(PutObjectRequest.newBuilder()
                        .bucket(bucket)
                        .key(objectName)
                        .body(BinaryData.fromBytes(bytes))
                        .build());
                log.info("OSS 已保存文件，Bucket={}，对象名={}，请求 ID={}", bucket, objectName, result.requestId());
            }
        } catch (Exception ex) {
            throw new BaseException(MessageConstant.UPLOAD_FAILED, ex);
        }

        String baseUrl = properties.getUrl();
        if (!StringUtils.hasText(baseUrl)) {
            baseUrl = properties.isCname() ? endpoint : "https://" + bucket + ".oss-" + region + ".aliyuncs.com";
        }
        String encodedKey = URLEncoder.encode(objectName, StandardCharsets.UTF_8)
                .replace("+", "%20").replace("%2F", "/");
        return baseUrl.replaceAll("/+$", "") + "/" + encodedKey;
    }
}
