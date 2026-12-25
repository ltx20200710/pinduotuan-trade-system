package com.ltx.trade.service;
import com.ltx.trade.common.BizException;
import com.ltx.trade.domain.Models.*;
import com.ltx.trade.repo.TradeRepository;
import com.ltx.trade.stock.StockGateway;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
/** 商品与拼团活动目录：查询（关键字/分类/分页）与管理端维护，写入前统一做参数校验。 */
@Service
public class CatalogService {
    private static final Set<String> PRODUCT_STATUS = Set.of("ON_SALE", "OFF_SALE");
    private static final Set<String> ACTIVITY_STATUS = Set.of("OPEN", "CLOSED");
    private static final Set<String> DISCOUNT_TYPES = Set.of("GROUP_PRICE", "PERCENT_OFF", "FIXED_OFF", "NONE");
    private static final Set<String> CROWD_TAGS = Set.of("ALL", "NEW_USER", "VIP", "NORMAL");
    private final TradeRepository repo;
    private final StockGateway stockGateway;
    public CatalogService(TradeRepository repo, StockGateway stockGateway) {
        this.repo = repo; this.stockGateway = stockGateway;
    }
    public record Page<T>(List<T> list, long total, int page, int size) {}
    public List<Product> products() { return repo.listProducts(); }
    public Page<Product> products(String keyword, String category, int page, int size) {
        return new Page<>(repo.searchProducts(keyword, category, (page - 1) * size, size),
                repo.countProducts(keyword, category), page, size);
    }
    public Product product(long id) { return repo.findProduct(id).orElseThrow(() -> BizException.notFound("商品不存在")); }
    public List<Activity> activities() { return repo.listActivities(); }
    public Page<Activity> activities(String keyword, String category, int page, int size) {
        return new Page<>(repo.searchActivities(keyword, category, (page - 1) * size, size),
                repo.countActivities(keyword, category), page, size);
    }
    public Activity activity(long id) { return repo.findActivity(id).orElseThrow(() -> BizException.notFound("活动不存在")); }
    public Stock stock(long activityId) { return repo.findStock(activityId).orElseThrow(() -> BizException.notFound("库存不存在")); }
    /** 活动列表批量拼装数据：一次 IN 查询取全部商品/库存，避免逐活动 2 次查询的 N+1。 */
    public java.util.Map<Long, Product> productsByIds(java.util.Collection<Long> ids) {
        java.util.Map<Long, Product> m = new java.util.HashMap<>();
        repo.findProductsByIds(new java.util.LinkedHashSet<>(ids)).forEach(p -> m.put(p.id(), p));
        return m;
    }
    public java.util.Map<Long, Stock> stocksByActivityIds(java.util.Collection<Long> activityIds) {
        java.util.Map<Long, Stock> m = new java.util.HashMap<>();
        repo.findStockByActivityIds(new java.util.LinkedHashSet<>(activityIds)).forEach(st -> m.put(st.activityId(), st));
        return m;
    }

    @Transactional
    public Product createProduct(String name, String desc, String img, String category, long price, Integer salesCount, String status) {
        validateProduct(name, price, status);
        long id = repo.insertProduct(name.trim(), desc, img == null ? "" : img,
                category == null || category.isBlank() ? "综合" : category.trim(), price,
                salesCount == null ? 0 : Math.max(0, salesCount), status == null ? "ON_SALE" : status);
        return product(id);
    }
    @Transactional
    public Product updateProduct(long id, String name, String desc, String img, String category, long price, Integer salesCount, String status) {
        Product old = product(id);
        // 未传字段保留原值，避免管理端局部更新把分类/销量/状态冲掉
        String newName = name == null || name.isBlank() ? old.name() : name.trim();
        long newPrice = price <= 0 ? old.originalPrice() : price;
        String newStatus = status == null ? old.status() : status;
        validateProduct(newName, newPrice, newStatus);
        repo.updateProduct(id, newName, desc == null ? old.description() : desc,
                img == null ? old.imageUrl() : img,
                category == null || category.isBlank() ? old.category() : category.trim(),
                newPrice, salesCount == null ? old.salesCount() : Math.max(0, salesCount), newStatus);
        return product(id);
    }
    @Transactional
    public void deleteProduct(long id) {
        if (repo.countActivitiesByProduct(id) > 0) throw BizException.conflict("商品下存在拼团活动，不能删除");
        if (repo.deleteProduct(id) == 0) throw BizException.notFound("商品不存在");
    }
    @Transactional
    public Activity createActivity(long productId, String title, long groupPrice, int target,
                                   String dtype, long dvalue, String crowd, String status, int stock,
                                   LocalDateTime startTime, LocalDateTime endTime) {
        Product p = product(productId);
        validateActivity(p, title, groupPrice, target, dtype, dvalue, crowd, status, startTime, endTime);
        if (stock < 0 || stock > 1_000_000) throw BizException.badRequest("活动库存须在 0-1000000 之间");
        long id = repo.insertActivity(productId, title.trim(), groupPrice, target,
                dtype == null ? "GROUP_PRICE" : dtype, dvalue, crowd == null ? "ALL" : crowd,
                status == null ? "OPEN" : status, stock, startTime, endTime);
        stockGateway.initStock(id, stock);
        return activity(id);
    }
    @Transactional
    public Activity updateActivity(long id, String title, long groupPrice, int target,
                                   String dtype, long dvalue, String crowd, String status,
                                   LocalDateTime startTime, LocalDateTime endTime) {
        Activity old = activity(id);
        Product p = product(old.productId());
        String newTitle = title == null || title.isBlank() ? old.title() : title.trim();
        long newPrice = groupPrice <= 0 ? old.groupPrice() : groupPrice;
        int newTarget = target <= 0 ? old.targetSize() : target;
        String newType = dtype == null ? old.discountType() : dtype;
        String newCrowd = crowd == null ? old.crowdTag() : crowd;
        String newStatus = status == null ? old.status() : status;
        LocalDateTime newStart = startTime == null ? old.startTime() : startTime;
        LocalDateTime newEnd = endTime == null ? old.endTime() : endTime;
        validateActivity(p, newTitle, newPrice, newTarget, newType, dvalue, newCrowd, newStatus, newStart, newEnd);
        repo.updateActivity(id, newTitle, newPrice, newTarget, newType, dvalue, newCrowd, newStatus, newStart, newEnd);
        return activity(id);
    }
    @Transactional
    public void deleteActivity(long id) {
        if (repo.countOrdersByActivity(id) > 0) throw BizException.conflict("活动已有订单，不能删除，可改为关闭状态");
        if (repo.deleteActivity(id) == 0) throw BizException.notFound("活动不存在");
    }
    @Transactional
    public Stock addStock(long activityId, int quantity) {
        if (quantity <= 0 || quantity > 1_000_000) throw BizException.badRequest("补货数量须在 1-1000000 之间");
        stock(activityId);
        repo.addStock(activityId, quantity);
        stockGateway.addStock(activityId, quantity);
        return stock(activityId);
    }
    private void validateProduct(String name, long price, String status) {
        if (name == null || name.isBlank() || name.length() > 128) throw BizException.badRequest("商品名不能为空且不超过 128 个字符");
        if (price <= 0) throw BizException.badRequest("商品价格须大于 0");
        if (status != null && !PRODUCT_STATUS.contains(status)) throw BizException.badRequest("商品状态不合法");
    }
    private void validateActivity(Product p, String title, long groupPrice, int target, String dtype,
                                  long dvalue, String crowd, String status,
                                  LocalDateTime startTime, LocalDateTime endTime) {
        if (title == null || title.isBlank() || title.length() > 128) throw BizException.badRequest("活动标题不能为空且不超过 128 个字符");
        if (groupPrice <= 0 || groupPrice > p.originalPrice()) throw BizException.badRequest("拼团价须大于 0 且不高于商品原价");
        if (target < 1 || target > 100) throw BizException.badRequest("成团人数须在 1-100 之间");
        if (dtype != null && !DISCOUNT_TYPES.contains(dtype)) throw BizException.badRequest("优惠类型不合法");
        if ("PERCENT_OFF".equals(dtype) && (dvalue < 0 || dvalue > 90)) throw BizException.badRequest("折扣百分比须在 0-90 之间");
        if ("FIXED_OFF".equals(dtype) && (dvalue < 0 || dvalue >= groupPrice)) throw BizException.badRequest("直减金额须小于拼团价");
        if (crowd != null && !CROWD_TAGS.contains(crowd)) throw BizException.badRequest("人群标签不合法");
        if (status != null && !ACTIVITY_STATUS.contains(status)) throw BizException.badRequest("活动状态不合法");
        if (startTime != null && endTime != null && !endTime.isAfter(startTime))
            throw BizException.badRequest("活动结束时间须晚于开始时间");
    }
}
