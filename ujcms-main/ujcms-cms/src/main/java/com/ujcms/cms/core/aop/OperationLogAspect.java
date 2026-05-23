package com.ujcms.cms.core.aop;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.ujcms.cms.core.domain.OperationLog;
import com.ujcms.cms.core.domain.OperationLogExt;
import com.ujcms.cms.core.domain.User;
import com.ujcms.cms.core.service.OperationLogService;
import com.ujcms.cms.core.service.UserService;
import com.ujcms.cms.core.support.Constants;
import com.ujcms.cms.core.support.Contexts;
import com.ujcms.cms.core.support.Props;
import com.ujcms.common.web.Servlets;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.AfterThrowing;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Optional;

/**
 * 操作日志切面
 *
 * @author PONY
 */
@Aspect
@Component
public class OperationLogAspect {
    private static final Logger logger = LoggerFactory.getLogger(OperationLogAspect.class);

    private final UserService userService;
    private final OperationLogService service;
    private final Props props;

    public OperationLogAspect(UserService userService, OperationLogService service, Props props) {
        this.userService = userService;
        this.service = service;
        this.props = props;
    }

    /**
     * 切入点
     */
    @Pointcut("@annotation(com.ujcms.cms.core.aop.annotations.OperationLog)")
    private void pointcut() {
    }


    @AfterReturning(pointcut = "pointcut()", returning = "result")
    public void doAfterReturning(JoinPoint joinPoint, Object result) {
        try {
            OperationLog bean = operationLog(joinPoint);
            bean.setResponseEntity(toJsonString(result));
            bean.setStatus(OperationLog.STATUS_SUCCESS);
            asyncInsert(bean);
        } catch (Exception e) {
            logger.error("Operation log recording failed: {}", e.getMessage(), e);
        }
    }

    @AfterThrowing(pointcut = "pointcut()", throwing = "exception")
    public void doAfterThrowing(JoinPoint joinPoint, Exception exception) {
        try {
            OperationLog bean = operationLog(joinPoint);
            bean.setResponseEntity(ExceptionUtils.getStackTrace(exception));
            bean.setStatus(OperationLog.STATUS_FAILURE);
            asyncInsert(bean);
        } catch (Exception e) {
            logger.error("Operation log recording failed: {}", e.getMessage(), e);
        }
    }

    private void asyncInsert(OperationLog bean) {
        OperationLogExt ext = deepCopyExt(bean.getExt());
        service.asyncInsert(bean, ext);
    }

    private static String toJsonString(Object result) {
        try {
            return Constants.MAPPER.writeValueAsString(result);
        } catch (JsonProcessingException e) {
            return "{\"serializationError\":\"" + e.getMessage() + "\"}";
        }
    }

    private OperationLog operationLog(JoinPoint joinPoint) throws JsonProcessingException {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        HttpServletRequest request = attributes != null ? attributes.getRequest() : null;
        User user = Optional.ofNullable(Contexts.findCurrentUser()).orElseGet(() -> userService.anonymous());

        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = signature.getMethod();
        com.ujcms.cms.core.aop.annotations.OperationLog annotation =
                method.getAnnotation(com.ujcms.cms.core.aop.annotations.OperationLog.class);

        OperationLog bean = new OperationLog();
        bean.setModule(annotation.module());
        bean.setName(annotation.module() + "." + annotation.operation());
        String deleteSiteName = "site.delete";
        if (deleteSiteName.equalsIgnoreCase(bean.getName())) {
            bean.setSiteId(Optional.ofNullable(Contexts.findCurrentSite())
                    .map(site -> site.getConfig().getDefaultSiteId()).orElse(0L));
        } else {
            bean.setSiteId(Optional.ofNullable(Contexts.findCurrentSite())
                    .map(com.ujcms.cms.core.domain.Site::getId).orElse(0L));
        }
        bean.setType(annotation.type().getType());
        bean.setUserId(user.getId());

        if (request != null) {
            bean.setRequestMethod(request.getMethod());
            bean.setIp(Servlets.getRemoteAddr(request, props.getIpProxyDepth()));
            bean.setRequestUrl(request.getRequestURL().toString());
        } else {
            bean.setRequestMethod("UNKNOWN");
            bean.setIp("127.0.0.1");
            bean.setRequestUrl("UNKNOWN");
        }

        bean.setAudit(user.isAuditObject());
        bean.setStatus(OperationLog.STATUS_SUCCESS);

        Object[] args = joinPoint.getArgs();
        Parameter[] params = method.getParameters();
        for (int i = 0, len = params.length; i < len; i += 1) {
            if (params[i].isAnnotationPresent(RequestBody.class)) {
                bean.setRequestBody(Constants.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(args[i]));
                break;
            }
        }
        return bean;
    }

    private static OperationLogExt deepCopyExt(OperationLogExt source) {
        try {
            String json = Constants.MAPPER.writeValueAsString(source);
            return Constants.MAPPER.readValue(json, OperationLogExt.class);
        } catch (JsonProcessingException e) {
            logger.error("Failed to deep copy OperationLogExt: {}", e.getMessage(), e);
            OperationLogExt fallback = new OperationLogExt();
            if (source != null) {
                fallback.setRequestUrl(source.getRequestUrl());
                fallback.setRequestBody(source.getRequestBody());
                fallback.setResponseEntity(source.getResponseEntity());
                fallback.setExceptionStack(source.getExceptionStack());
            }
            return fallback;
        }
    }
}
