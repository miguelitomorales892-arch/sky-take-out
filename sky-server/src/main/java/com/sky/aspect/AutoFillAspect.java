package com.sky.aspect;


import com.sky.annotation.AutoFill;
import com.sky.constant.AutoFillConstant;
import com.sky.context.BaseContext;
import com.sky.enumeration.OperationType;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 自动填充切面，实现公共字段自动填充处理逻辑
 */
@Aspect
@Component
@Slf4j
public class AutoFillAspect {
    /**
     * 前置通知  在通知中进行公共字段赋值
     */
    @Before("@annotation(com.sky.annotation.AutoFill)")
    public void autoFillBefore(JoinPoint joinPoint){
        log.info("进行公共字段赋值");

        //获取到当前被拦截的方法上的数据库操作类型
        MethodSignature methodSignature = (MethodSignature) joinPoint.getSignature();
        AutoFill autoFill = AopUtils.getMostSpecificMethod(methodSignature.getMethod(), joinPoint.getTarget().getClass())
                .getAnnotation(AutoFill.class);
        OperationType operationType = autoFill.value();//获得数据库的操作类型

        //获取到当前被拦截的方法的参数--实体对象‘
        Object[] args = joinPoint.getArgs();
        if (args == null || args.length == 0) return;
        Object entity = args[0];

        //准备赋值的数据
        LocalDateTime now = LocalDateTime.now();
        Long currentId = BaseContext.getCurrentId();

        Class<?> entityType = entity.getClass();
        try {
            if (operationType == OperationType.INSERT) {
                entityType.getMethod(AutoFillConstant.SET_CREATE_TIME, LocalDateTime.class).invoke(entity, now);
                entityType.getMethod(AutoFillConstant.SET_CREATE_USER, Long.class).invoke(entity, currentId);
            }
            entityType.getMethod(AutoFillConstant.SET_UPDATE_TIME, LocalDateTime.class).invoke(entity, now);
            entityType.getMethod(AutoFillConstant.SET_UPDATE_USER, Long.class).invoke(entity, currentId);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("自动填充公共字段失败，实体为 " + entityType.getName(), e);
        }
    }
}
