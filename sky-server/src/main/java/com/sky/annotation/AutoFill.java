package com.sky.annotation;

import com.sky.enumeration.OperationType;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)  // 只能贴在方法上
@Retention(RetentionPolicy.RUNTIME) // 运行时保留，AOP才能读到

public @interface AutoFill {
    OperationType value();
}
