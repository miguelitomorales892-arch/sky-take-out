package com.sky.controller.admin;

import com.sky.exception.BaseException;
import com.sky.result.Result;
import com.sky.utils.AliOssUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

/**
 * 通用接口
 */
@RestController
@RequestMapping("/admin/common")
@Tag(name = "通用接口")
@RequiredArgsConstructor
@Slf4j
public class CommonController {

    private static final DateTimeFormatter UPLOAD_MONTH_FORMAT = DateTimeFormatter.ofPattern("uuuu/MM", Locale.ROOT);

    private final AliOssUtil aliOssUtil;

    @PostMapping("/upload")
    @Operation(summary = "文件上传")
    public Result<String> upload(@RequestParam("file") MultipartFile file) {
        if (file.isEmpty()) {
            throw new BaseException("上传文件不能为空");
        }

        String extension = StringUtils.getFilenameExtension(file.getOriginalFilename());
        String objectName = YearMonth.now().format(UPLOAD_MONTH_FORMAT) + "/" + UUID.randomUUID();
        if (extension != null && extension.matches("[a-zA-Z0-9]{1,16}")) {
            objectName += "." + extension;
        }
        log.info("开始上传文件，对象名={}，大小={} 字节", objectName, file.getSize());
        return Result.success(aliOssUtil.upload(file::getBytes, objectName));
    }
}
