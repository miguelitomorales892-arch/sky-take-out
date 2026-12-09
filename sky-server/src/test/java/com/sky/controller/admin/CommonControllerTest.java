package com.sky.controller.admin;

import com.sky.constant.MessageConstant;
import com.sky.handler.GlobalExceptionHandler;
import com.sky.properties.AliOssProperties;
import com.sky.utils.AliOssUtil;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CommonControllerTest {

    @Test
    void uploadsWithV4AndReportsOssRejection() throws Exception {
        byte[] content = {1, 2, 3};
        AtomicReference<byte[]> requestBody = new AtomicReference<>();
        AtomicReference<String> authorization = new AtomicReference<>();
        AtomicReference<String> objectPath = new AtomicReference<>();
        AtomicBoolean rejectUpload = new AtomicBoolean();
        HttpServer oss = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        oss.createContext("/", exchange -> {
            try (exchange) {
                requestBody.set(exchange.getRequestBody().readAllBytes());
                authorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
                objectPath.set(exchange.getRequestURI().getPath());
                if (rejectUpload.get()) {
                    byte[] error = "<Error><Code>AccessDenied</Code></Error>".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/xml");
                    exchange.sendResponseHeaders(403, error.length);
                    exchange.getResponseBody().write(error);
                } else {
                    exchange.getResponseHeaders().set("x-oss-request-id", "test-upload-request");
                    exchange.sendResponseHeaders(200, -1);
                }
            }
        });
        oss.start();

        try {
            AliOssProperties properties = new AliOssProperties();
            properties.setRegion("cn-hangzhou");
            properties.setBucketName("test-bucket");
            properties.setAccessKeyId("test-id");
            properties.setAccessKeySecret("test-secret");
            properties.setEndpoint("http://127.0.0.1:" + oss.getAddress().getPort());
            properties.setCname(true);
            CommonController controller = new CommonController(new AliOssUtil(properties));
            MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                    .setControllerAdvice(new GlobalExceptionHandler())
                    .build();
            MockMultipartFile file = new MockMultipartFile("file", "dish.png", "image/png", content);
            YearMonth monthBeforeUpload = YearMonth.now();

            ResultActions uploaded = mvc.perform(multipart("/admin/common/upload").file(file))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(1));

            assertThat(requestBody.get()).isEqualTo(content);
            assertThat(authorization.get()).startsWith("OSS4-HMAC-SHA256 ");
            // SDK 对回环地址使用路径风格，在请求路径中加上 Bucket 名。
            assertThat(objectPath.get()).matches("/test-bucket/[0-9]{4}/[0-9]{2}/[0-9a-f-]+\\.png");
            String objectName = objectPath.get().substring("/test-bucket/".length());
            YearMonth objectMonth = YearMonth.parse(objectName.substring(0, 7),
                    DateTimeFormatter.ofPattern("uuuu/MM", Locale.ROOT));
            assertThat(objectMonth).isIn(monthBeforeUpload, YearMonth.now());
            uploaded.andExpect(jsonPath("$.data").value(properties.getEndpoint() + "/" + objectName));

            rejectUpload.set(true);
            mvc.perform(multipart("/admin/common/upload").file(file))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.msg").value(MessageConstant.UPLOAD_FAILED))
                    .andExpect(jsonPath("$.data").doesNotExist());
        } finally {
            oss.stop(0);
        }
    }
}
