package com.sky.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

/**
 * 接收员工登录请求中的用户名和密码。
 * 原先用 Swagger 2 的 ApiModel 和 ApiModelProperty 描述模型与字段，现在统一用 OpenAPI 3 的 Schema。
 */
@Data
@Schema(description = "员工登录时传递的数据模型")
public class EmployeeLoginDTO implements Serializable {

    @Schema(description = "用户名")
    private String username;

    @Schema(description = "密码")
    private String password;

}
