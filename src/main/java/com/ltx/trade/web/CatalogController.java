package com.ltx.trade.web;

import com.ltx.trade.domain.Models.Activity;
import com.ltx.trade.domain.Models.Product;
import com.ltx.trade.domain.Models.Stock;
import com.ltx.trade.service.CatalogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 商品与拼团活动浏览接口（公开）：支持搜索/分类过滤、显式分页与批量拼装防 N+1。 */
@RestController
public class CatalogController {
    private final CatalogService catalog;

    public CatalogController(CatalogService catalog) { this.catalog = catalog; }

    @GetMapping("/api/products")
    public Api.Response<?> products(@RequestParam(required = false) String keyword,
                                    @RequestParam(required = false) String category,
                                    @RequestParam(required = false) Integer page,
                                    @RequestParam(required = false) Integer size) {
        WebSupport.Paging pg = WebSupport.paging(page, size);
        var result = catalog.products(keyword, category, pg.page(), pg.size());
        return Api.ok(pg.requested()
                ? Api.page(result.list(), result.total(), result.page(), result.size())
                : result.list());
    }

    @GetMapping("/api/products/{id}")
    public Api.Response<Product> product(@PathVariable long id) {
        return Api.ok(catalog.product(id));
    }

    @GetMapping("/api/activities")
    public Api.Response<?> activities(@RequestParam(required = false) String keyword,
                                      @RequestParam(required = false) String category,
                                      @RequestParam(required = false) Integer page,
                                      @RequestParam(required = false) Integer size) {
        WebSupport.Paging pg = WebSupport.paging(page, size);
        var result = catalog.activities(keyword, category, pg.page(), pg.size());
        List<Map<String, Object>> list = activityViews(result.list());
        return Api.ok(pg.requested() ? Api.page(list, result.total(), result.page(), result.size()) : list);
    }

    @GetMapping("/api/activities/{id}")
    public Api.Response<Map<String, Object>> activity(@PathVariable long id) {
        return Api.ok(activityView(catalog.activity(id)));
    }

    private Map<String, Object> activityView(Activity a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("activity", a);
        m.put("product", catalog.product(a.productId()));
        m.put("stock", catalog.stock(a.id()));
        return m;
    }

    /** 列表拼装走批量查询（商品/库存各一次 IN 查询），避免 N+1。 */
    private List<Map<String, Object>> activityViews(List<Activity> activities) {
        Map<Long, Product> products = catalog.productsByIds(
                activities.stream().map(Activity::productId).toList());
        Map<Long, Stock> stocks = catalog.stocksByActivityIds(
                activities.stream().map(Activity::id).toList());
        return activities.stream().map(a -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("activity", a);
            m.put("product", products.get(a.productId()));
            m.put("stock", stocks.get(a.id()));
            return m;
        }).toList();
    }
}
