package com.sky.properties;

import lombok.Data;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

@Component
@ConfigurationProperties(prefix = "sky.jwt")
@Data
public class JwtProperties implements InitializingBean {

    /**
     * 管理端员工生成jwt令牌相关配置
     */
    private String adminSecretKey;
    private long adminTtl;
    private String adminTokenName;

    /**
     * 用户端微信用户生成jwt令牌相关配置
     */
    private String userSecretKey;
    private long userTtl;
    private String userTokenName;

    @Override
    public void afterPropertiesSet() {
        Assert.isTrue(StringUtils.hasText(adminSecretKey) && adminSecretKey.length() >= 32
                        && StringUtils.hasText(userSecretKey) && userSecretKey.length() >= 32
                        && !adminSecretKey.equals(userSecretKey),
                "Configure distinct JWT signing keys of at least 32 characters for admin and user");
    }
}
