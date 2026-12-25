package com.ltx.trade.web;

import com.ltx.trade.common.BizException;
import jakarta.servlet.http.HttpServletRequest;

/** REST 层公共辅助：解析当前登录用户 ID 与统一分页参数。 */
final class WebSupport {
    private WebSupport() {}

    record Paging(int page, int size, boolean requested) {}

    static long userId(HttpServletRequest req) {
        return (Long) req.getAttribute("userId");
    }

    static Paging paging(Integer page, Integer size) {
        if (page == null && size == null) return new Paging(1, Integer.MAX_VALUE, false);
        int p = page == null ? 1 : page;
        int s = size == null ? 20 : size;
        if (p < 1) throw BizException.badRequest("page 须大于等于 1");
        if (s < 1 || s > 100) throw BizException.badRequest("size 须在 1-100 之间");
        return new Paging(p, s, true);
    }
}
