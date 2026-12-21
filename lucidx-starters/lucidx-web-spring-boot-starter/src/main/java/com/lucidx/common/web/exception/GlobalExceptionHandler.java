package com.lucidx.common.web.exception;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.context.TraceContext;
import com.lucidx.common.permission.SensitiveLogSanitizer;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.stream.Collectors;

/**
 * 全局异常处理：把任何异常都收敛成 {@link R} 结构，前端只需要认 {@code code}。
 *
 * <p><b>HTTP 状态码映射规则</b>（约定死了，不在各处各自解释）：</p>
 * <table border="1">
 *   <tr><th>场景</th><th>HTTP</th><th>R.code</th></tr>
 *   <tr><td>业务异常（默认）</td><td>200</td><td>业务码（如 1003 冲突）</td></tr>
 *   <tr><td>未认证</td><td>401</td><td>401</td></tr>
 *   <tr><td>无权限</td><td>403</td><td>403</td></tr>
 *   <tr><td>参数校验失败</td><td>400</td><td>1001</td></tr>
 *   <tr><td>上传内容超限</td><td>413</td><td>1001</td></tr>
 *   <tr><td>路径不存在</td><td>404</td><td>1002</td></tr>
 *   <tr><td>未捕获异常</td><td>500</td><td>500</td></tr>
 * </table>
 *
 * <p>业务异常为什么给 200：前端 axios 拦截器以 {@code R.code} 为唯一判据（设计 4.6），
 * 若把「角色编码已存在」这类正常分支也弄成 4xx，浏览器控制台会刷满红色报错，掩盖真正的问题。</p>
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<R<Void>> handleAccessDenied(org.springframework.security.access.AccessDeniedException ignored) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(withTrace(R.fail(ErrorCode.FORBIDDEN)));
    }

    @ExceptionHandler(org.springframework.security.core.AuthenticationException.class)
    public ResponseEntity<R<Void>> handleAuthentication(org.springframework.security.core.AuthenticationException ignored) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(withTrace(R.fail(ErrorCode.UNAUTHORIZED)));
    }

    @ExceptionHandler(ServiceException.class)
    public ResponseEntity<R<Void>> handleServiceException(ServiceException e) {
        HttpStatus status = switch (e.getCode()) {
            case 401 -> HttpStatus.UNAUTHORIZED;
            case 403 -> HttpStatus.FORBIDDEN;
            case 500 -> HttpStatus.INTERNAL_SERVER_ERROR;
            default -> HttpStatus.OK;
        };
        if (status.is5xxServerError()) {
            log.error("业务异常(5xx) code={} msg={} traceId={} location={}", e.getCode(),
                SensitiveLogSanitizer.message(e.getMessage()), TraceContext.get(), SensitiveLogSanitizer.exceptionSummary(e));
        } else {
            log.debug("业务异常 code={} msg={}", e.getCode(), SensitiveLogSanitizer.message(e.getMessage()));
        }
        return ResponseEntity.status(status).body(withTrace(R.<Void>fail(e.getCode(), SensitiveLogSanitizer.message(e.getMessage()))));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, BindException.class})
    public ResponseEntity<R<Void>> handleBindException(BindException e) {
        String detail = e.getBindingResult().getFieldErrors().stream()
            .map(this::describeFieldError)
            .collect(Collectors.joining("; "));
        return badRequest(detail.isBlank() ? ErrorCode.PARAM_INVALID.getMessage() : detail);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<R<Void>> handleHandlerMethodValidation(HandlerMethodValidationException e) {
        String detail = e.getAllErrors().stream()
            .map(MessageSourceResolvable::getDefaultMessage)
            .collect(Collectors.joining("; "));
        return badRequest(detail.isBlank() ? ErrorCode.PARAM_INVALID.getMessage() : detail);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<R<Void>> handleConstraintViolation(ConstraintViolationException e) {
        String detail = e.getConstraintViolations().stream()
            .map(violation -> violation.getPropertyPath() + ": " + violation.getMessage())
            .collect(Collectors.joining("; "));
        return badRequest(detail.isBlank() ? ErrorCode.PARAM_INVALID.getMessage() : detail);
    }

    @ExceptionHandler({
        MissingRequestHeaderException.class,
        MissingServletRequestParameterException.class,
        MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<R<Void>> handleMissingOrMismatch(Exception e) {
        return badRequest("参数缺失或类型不正确");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<R<Void>> handleUploadLimit(MaxUploadSizeExceededException error) {
        return ResponseEntity.status(413)
            .body(withTrace(R.fail(ErrorCode.PARAM_INVALID, "文件或请求大小超出限制")));
    }

    @ExceptionHandler({MissingServletRequestPartException.class, MultipartException.class})
    public ResponseEntity<R<Void>> handleInvalidUpload(Exception error) {
        log.warn("上传解析失败 traceId={} location={}", TraceContext.get(), SensitiveLogSanitizer.exceptionSummary(error));
        return badRequest("缺少文件或上传请求格式无效");
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<R<Void>> handleNotReadable(HttpMessageNotReadableException e) {
        // 不把 Jackson 的原始报错抛给前端：里面常带类名与字段结构
        return badRequest("请求体格式错误");
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<R<Void>> handleNoResource(NoResourceFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(withTrace(R.fail(ErrorCode.NOT_FOUND, "接口不存在: " + e.getResourcePath())));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<R<Void>> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
            .body(withTrace(R.fail(ErrorCode.PARAM_INVALID, "不支持的请求方法: " + e.getMethod())));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<R<Void>> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException e) {
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
            .body(withTrace(R.fail(ErrorCode.PARAM_INVALID, "不支持的 Content-Type: " + e.getContentType())));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<R<Void>> handleUnexpected(Exception e) {
        log.error("未捕获异常 traceId={} location={}", TraceContext.get(), SensitiveLogSanitizer.exceptionSummary(e));
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(withTrace(R.fail(ErrorCode.SYSTEM_ERROR)));
    }

    private ResponseEntity<R<Void>> badRequest(String detail) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(withTrace(R.fail(ErrorCode.PARAM_INVALID, SensitiveLogSanitizer.message(detail))));
    }

    private String describeFieldError(FieldError fieldError) {
        if (SensitiveLogSanitizer.sensitiveKey(fieldError.getField())) {
            return "受保护字段 " + fieldError.getField() + " 格式或值不正确";
        }
        return fieldError.getField() + ": " + fieldError.getDefaultMessage();
    }

    private R<Void> withTrace(R<Void> body) {
        return body.withTraceId(TraceContext.get());
    }
}
