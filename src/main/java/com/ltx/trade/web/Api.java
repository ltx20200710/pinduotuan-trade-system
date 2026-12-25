package com.ltx.trade.web;
import com.ltx.trade.common.BizException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
/** 统一响应结构 {code,message,data} 与全局异常处理：对外只返回业务文案，内部异常细节仅记日志。 */
public final class Api {
    private Api() {}
    public record Response<T>(int code, String message, T data) {}
    public static <T> Response<T> ok(T data) { return new Response<>(0, "ok", data); }
    /** 分页结构：仅在调用方显式传 page/size 时使用，默认列表接口保持数组返回以兼容现有前端。 */
    public static Map<String, Object> page(List<?> list, long total, int page, int size) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("list", list); m.put("total", total); m.put("page", page); m.put("size", size);
        return m;
    }
    @RestControllerAdvice
    public static class Errors {
        private static final Logger log = LoggerFactory.getLogger(Errors.class);
        @ExceptionHandler(BizException.class)
        public ResponseEntity<Response<Object>> biz(BizException e) {
            return ResponseEntity.status(e.getCode()).body(new Response<>(e.getCode(), e.getMessage(), null));
        }
        @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
                IllegalArgumentException.class})
        public ResponseEntity<Response<Object>> badRequest(Exception e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(new Response<>(400, "请求参数不合法", null));
        }
        @ExceptionHandler(DuplicateKeyException.class)
        public ResponseEntity<Response<Object>> duplicate(DuplicateKeyException e) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(new Response<>(409, "数据已存在，请勿重复提交", null));
        }
        @ExceptionHandler(NoResourceFoundException.class)
        public ResponseEntity<Response<Object>> notFound(NoResourceFoundException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(new Response<>(404, "接口不存在", null));
        }
        @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
        public ResponseEntity<Response<Object>> methodNotAllowed(HttpRequestMethodNotSupportedException e) {
            return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                    .body(new Response<>(405, "请求方法不被允许", null));
        }
        @ExceptionHandler(Exception.class)
        public ResponseEntity<Response<Object>> other(Exception e) {
            log.error("未处理异常", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new Response<>(500, "服务器内部错误，请稍后重试", null));
        }
    }
}
