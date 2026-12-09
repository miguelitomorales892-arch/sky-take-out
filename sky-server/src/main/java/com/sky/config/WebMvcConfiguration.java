package com.sky.config;

import com.sky.interceptor.JwtTokenAdminInterceptor;
import com.sky.interceptor.JwtTokenUserInterceptor;
import com.sky.json.JacksonObjectMapper;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverters;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/**
 * 注册后台登录拦截器和接口文档。
 * 原先继承 WebMvcConfigurationSupport 接管 MVC 配置。现在实现 WebMvcConfigurer 来追加项目配置，
 * 由 Spring Boot 自动配置消息转换器和静态资源。
 */
@Configuration
@Slf4j
public class WebMvcConfiguration implements WebMvcConfigurer {

    @Autowired
    private JwtTokenAdminInterceptor jwtTokenAdminInterceptor;
    @Autowired
    private JwtTokenUserInterceptor jwtTokenUserInterceptor;

    /**
     * 为后台接口注册 JWT 拦截器，登录接口放行以便签发令牌。
     *
     * @param registry MVC 拦截器注册表
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        log.info("开始注册自定义拦截器...");
        registry.addInterceptor(jwtTokenAdminInterceptor)
                .addPathPatterns("/admin/**")
                .excludePathPatterns("/admin/employee/login");
        log.info("后台登录拦截器注册完毕...");
        registry.addInterceptor(jwtTokenUserInterceptor)
                .addPathPatterns("/user/**")
                .excludePathPatterns("/user/user/login")
                .excludePathPatterns("/user/shop/status");
        log.info("用户登录拦截器注册完毕...");
    }

    /**
     * 声明接口文档的标题、版本和描述。
     * 原先使用 Springfox 的 Docket 生成 Swagger 2 文档，现在由 springdoc 根据 OpenAPI 配置生成 OpenAPI 3 文档。
     */
    @Bean
    public OpenAPI apiDocs() {
        return new OpenAPI().info(new Info()
                .title("苍穹外卖项目接口文档")
                .version("2.0")
                .description("苍穹外卖项目接口文档"));
    }

    /**
     * 配置消息转换器。
     *
     * @param builder 消息转换器构建器
     */
    @Override
    public void configureMessageConverters(HttpMessageConverters.ServerBuilder builder) {
        builder.withJsonConverter(
                new JacksonJsonHttpMessageConverter(new JacksonObjectMapper()));
    }
}
