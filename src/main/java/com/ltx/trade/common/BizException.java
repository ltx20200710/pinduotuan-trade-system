package com.ltx.trade.common;
public class BizException extends RuntimeException {
    private final int code;
    public BizException(int code, String message) { super(message); this.code = code; }
    public int getCode() { return code; }
    public static BizException badRequest(String m) { return new BizException(400, m); }
    public static BizException unauthorized(String m) { return new BizException(401, m); }
    public static BizException forbidden(String m) { return new BizException(403, m); }
    public static BizException notFound(String m) { return new BizException(404, m); }
    public static BizException conflict(String m) { return new BizException(409, m); }
    public static BizException tooMany(String m) { return new BizException(429, m); }
}
