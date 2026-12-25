package com.ltx.trade.service;
import com.ltx.trade.common.BizException;
import com.ltx.trade.domain.Models.*;
import com.ltx.trade.repo.TradeRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
/**
 * 异步数据加载：CompletableFuture 并行查询用户/活动/商品/库存，独立线程池隔离。
 * 与串行加载结果一致（测试覆盖），任一失败整体失败，带超时保护。
 */
@Service
public class AsyncDataLoader {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AsyncDataLoader.class);
    private final TradeRepository repo;
    private final Executor executor;
    public AsyncDataLoader(TradeRepository repo, @Qualifier("dataLoadExecutor") Executor executor) {
        this.repo = repo; this.executor = executor;
    }
    public record Loaded(User user, Activity activity, Product product, Stock stock) {}
    public Loaded loadParallel(long userId, long activityId) {
        CompletableFuture<User> fu = CompletableFuture.supplyAsync(
                () -> repo.findUserById(userId).orElseThrow(() -> BizException.notFound("用户不存在")), executor);
        CompletableFuture<Activity> fa = CompletableFuture.supplyAsync(
                () -> repo.findActivity(activityId).orElseThrow(() -> BizException.notFound("拼团活动不存在")), executor);
        CompletableFuture<Product> fp = fa.thenApplyAsync(
                a -> repo.findProduct(a.productId()).orElseThrow(() -> BizException.notFound("商品不存在")), executor);
        CompletableFuture<Stock> fs = CompletableFuture.supplyAsync(
                () -> repo.findStock(activityId).orElseThrow(() -> BizException.notFound("库存未初始化")), executor);
        try {
            CompletableFuture.allOf(fu, fa, fp, fs).get(3, TimeUnit.SECONDS);
            return new Loaded(fu.join(), fa.join(), fp.join(), fs.join());
        } catch (BizException e) {
            cancelAll(fu, fa, fp, fs);
            throw e;
        } catch (InterruptedException e) {
            cancelAll(fu, fa, fp, fs);
            Thread.currentThread().interrupt();
            throw new BizException(500, "数据加载被中断，请稍后重试");
        } catch (Exception e) {
            cancelAll(fu, fa, fp, fs);
            Throwable cause = e.getCause();
            if (cause instanceof BizException be) throw be;
            log.warn("并行加载数据失败 userId={} activityId={}", userId, activityId, e);
            throw new BizException(500, "数据加载失败，请稍后重试");
        }
    }
    private static void cancelAll(CompletableFuture<?>... futures) {
        for (CompletableFuture<?> f : futures) {
            if (!f.isDone()) f.cancel(true);
        }
    }
    public Loaded loadSerial(long userId, long activityId) {
        User u = repo.findUserById(userId).orElseThrow(() -> BizException.notFound("用户不存在"));
        Activity a = repo.findActivity(activityId).orElseThrow(() -> BizException.notFound("拼团活动不存在"));
        Product p = repo.findProduct(a.productId()).orElseThrow(() -> BizException.notFound("商品不存在"));
        Stock s = repo.findStock(activityId).orElseThrow(() -> BizException.notFound("库存未初始化"));
        return new Loaded(u, a, p, s);
    }
}
