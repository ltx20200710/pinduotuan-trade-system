package com.ltx.trade.repo;
import com.ltx.trade.domain.Models.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
@Repository
public class TradeRepository {
    private final JdbcTemplate jdbc;
    /** H2 会返回全部生成列（含 created_at），MySQL 只返回 id，统一从 key map 取 id。 */
    private static long keyOf(KeyHolder kh) {
        if (kh.getKeys() != null && kh.getKeys().get("id") instanceof Number n) return n.longValue();
        return kh.getKey().longValue();
    }
    public TradeRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static final RowMapper<User> USER = (rs, i) -> new User(rs.getLong("id"), rs.getString("username"),
            rs.getString("password_hash"), rs.getString("nickname"), rs.getString("role"), rs.getString("crowd_tag"),
            rs.getString("status"), rs.getInt("token_version"));
    private static final RowMapper<Product> PRODUCT = (rs, i) -> new Product(rs.getLong("id"), rs.getString("name"),
            rs.getString("description"), rs.getString("image_url"), rs.getString("category"),
            rs.getLong("original_price"), rs.getInt("sales_count"), rs.getString("status"));
    private static final RowMapper<Activity> ACTIVITY = (rs, i) -> new Activity(rs.getLong("id"), rs.getLong("product_id"),
            rs.getString("title"), rs.getLong("group_price"), rs.getInt("target_size"), rs.getInt("joined_count"),
            rs.getString("discount_type"), rs.getLong("discount_value"), rs.getString("crowd_tag"), rs.getString("status"),
            rs.getTimestamp("start_at") == null ? null : rs.getTimestamp("start_at").toLocalDateTime(),
            rs.getTimestamp("end_at") == null ? null : rs.getTimestamp("end_at").toLocalDateTime());
    private static final RowMapper<Stock> STOCK = (rs, i) -> new Stock(rs.getLong("activity_id"), rs.getInt("total_stock"),
            rs.getInt("available_stock"), rs.getInt("locked_stock"), rs.getInt("sold_stock"));
    private static final RowMapper<Order> ORDER = (rs, i) -> new Order(rs.getLong("id"), rs.getString("order_no"),
            rs.getString("request_id"), rs.getLong("user_id"), rs.getLong("activity_id"), rs.getLong("product_id"),
            rs.getInt("quantity"), rs.getLong("original_amount"), rs.getLong("discount_amount"), rs.getLong("pay_amount"),
            rs.getString("status"), rs.getString("group_status"), rs.getString("pay_channel"),
            rs.getTimestamp("expire_at").toLocalDateTime(), rs.getTimestamp("created_at").toLocalDateTime(),
            rs.getString("receiver_name"), rs.getString("receiver_phone"), rs.getString("receiver_address"));
    private static final RowMapper<LocalMessage> MSG = (rs, i) -> new LocalMessage(rs.getLong("id"), rs.getString("message_id"),
            rs.getString("topic"), rs.getString("biz_key"), rs.getString("payload"), rs.getString("status"),
            rs.getInt("retry_count"), rs.getTimestamp("next_retry_at") == null ? null : rs.getTimestamp("next_retry_at").toLocalDateTime(),
            rs.getTimestamp("created_at").toLocalDateTime());

    public Optional<User> findUserByUsername(String u) {
        return jdbc.query("SELECT * FROM app_user WHERE username=?", USER, u).stream().findFirst();
    }
    public Optional<User> findUserById(long id) {
        return jdbc.query("SELECT * FROM app_user WHERE id=?", USER, id).stream().findFirst();
    }
    /** 管理端用户列表（按 id 升序）；对外视图由控制层剔除密码哈希与 token 版本号。 */
    public List<User> listUsers() {
        return jdbc.query("SELECT * FROM app_user ORDER BY id", USER);
    }
    public long insertUser(String username, String hash, String nickname, String role, String crowd) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(c -> { PreparedStatement ps = c.prepareStatement(
                "INSERT INTO app_user(username,password_hash,nickname,role,crowd_tag) VALUES(?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, username); ps.setString(2, hash); ps.setString(3, nickname); ps.setString(4, role); ps.setString(5, crowd); return ps; }, kh);
        return keyOf(kh);
    }
    public void updatePasswordHash(long userId, String hash) {
        jdbc.update("UPDATE app_user SET password_hash=? WHERE id=?", hash, userId);
    }
    /** 改密码：更新哈希并递增 token 版本号，全部旧 token 立即失效。 */
    public void updatePasswordAndBumpTokenVersion(long userId, String hash) {
        jdbc.update("UPDATE app_user SET password_hash=?, token_version=token_version+1 WHERE id=?", hash, userId);
    }
    /** 递增 token 版本号（无 jti 的旧 token 登出兜底）。 */
    public void bumpTokenVersion(long userId) {
        jdbc.update("UPDATE app_user SET token_version=token_version+1 WHERE id=?", userId);
    }
    /** 管理员禁用/启用用户：禁用同时递增 token 版本号，旧 token 立即失效。 */
    public int setUserStatus(long userId, String status) {
        return jdbc.update("UPDATE app_user SET status=?, token_version=token_version+1 WHERE id=?", status, userId);
    }
    /** LIKE 关键字转义：% _ 与转义符本身按字面匹配，配合 ESCAPE '!' 使用（H2/MySQL 通用）。 */
    private static String likePattern(String keyword) {
        return "%" + keyword.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }
    public List<Product> listProducts() { return searchProducts(null, null, 0, Integer.MAX_VALUE); }
    /** 商品搜索：keyword 匹配名称/描述，category 精确匹配；全部参数化绑定，无字符串拼接注入面。 */
    public List<Product> searchProducts(String keyword, String category, int offset, int limit) {
        StringBuilder sql = new StringBuilder("SELECT * FROM product WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (name LIKE ? ESCAPE '!' OR description LIKE ? ESCAPE '!')");
            args.add(likePattern(keyword.trim())); args.add(likePattern(keyword.trim()));
        }
        if (category != null && !category.isBlank()) { sql.append(" AND category=?"); args.add(category.trim()); }
        sql.append(" ORDER BY id LIMIT ? OFFSET ?"); args.add(limit); args.add(offset);
        return jdbc.query(sql.toString(), PRODUCT, args.toArray());
    }
    public long countProducts(String keyword, String category) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM product WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (name LIKE ? ESCAPE '!' OR description LIKE ? ESCAPE '!')");
            args.add(likePattern(keyword.trim())); args.add(likePattern(keyword.trim()));
        }
        if (category != null && !category.isBlank()) { sql.append(" AND category=?"); args.add(category.trim()); }
        Long n = jdbc.queryForObject(sql.toString(), Long.class, args.toArray());
        return n == null ? 0 : n;
    }
    public Optional<Product> findProduct(long id) { return jdbc.query("SELECT * FROM product WHERE id=?", PRODUCT, id).stream().findFirst(); }
    /** 批量查商品（活动列表拼装用，避免逐条查询的 N+1）。 */
    public List<Product> findProductsByIds(java.util.Collection<Long> ids) {
        if (ids.isEmpty()) return List.of();
        String marks = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        return jdbc.query("SELECT * FROM product WHERE id IN (" + marks + ")", PRODUCT, ids.toArray());
    }
    /** 批量查库存（活动列表拼装用，避免逐条查询的 N+1）。 */
    public List<Stock> findStockByActivityIds(java.util.Collection<Long> activityIds) {
        if (activityIds.isEmpty()) return List.of();
        String marks = String.join(",", java.util.Collections.nCopies(activityIds.size(), "?"));
        return jdbc.query("SELECT * FROM stock WHERE activity_id IN (" + marks + ")", STOCK, activityIds.toArray());
    }
    public long insertProduct(String name, String desc, String img, String category, long price, int salesCount, String status) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(c -> { PreparedStatement ps = c.prepareStatement(
                "INSERT INTO product(name,description,image_url,category,original_price,sales_count,status) VALUES(?,?,?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, name); ps.setString(2, desc); ps.setString(3, img); ps.setString(4, category);
            ps.setLong(5, price); ps.setInt(6, salesCount); ps.setString(7, status); return ps; }, kh);
        return keyOf(kh);
    }
    public int updateProduct(long id, String name, String desc, String img, String category, long price, int salesCount, String status) {
        return jdbc.update("UPDATE product SET name=?,description=?,image_url=?,category=?,original_price=?,sales_count=?,status=? WHERE id=?",
                name, desc, img, category, price, salesCount, status, id);
    }
    public int countActivitiesByProduct(long productId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM group_activity WHERE product_id=?", Integer.class, productId);
        return n == null ? 0 : n;
    }
    public int countOrdersByActivity(long activityId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM trade_order WHERE activity_id=?", Integer.class, activityId);
        return n == null ? 0 : n;
    }
    public int deleteProduct(long id) { return jdbc.update("DELETE FROM product WHERE id=?", id); }

    public List<Activity> listActivities() { return searchActivities(null, null, 0, Integer.MAX_VALUE); }
    /** 活动搜索：keyword 匹配活动标题/商品名称，category 按商品分类过滤。 */
    public List<Activity> searchActivities(String keyword, String category, int offset, int limit) {
        StringBuilder sql = new StringBuilder(
                "SELECT a.* FROM group_activity a JOIN product p ON p.id=a.product_id WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (a.title LIKE ? ESCAPE '!' OR p.name LIKE ? ESCAPE '!')");
            args.add(likePattern(keyword.trim())); args.add(likePattern(keyword.trim()));
        }
        if (category != null && !category.isBlank()) { sql.append(" AND p.category=?"); args.add(category.trim()); }
        sql.append(" ORDER BY a.id LIMIT ? OFFSET ?"); args.add(limit); args.add(offset);
        return jdbc.query(sql.toString(), ACTIVITY, args.toArray());
    }
    public long countActivities(String keyword, String category) {
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(*) FROM group_activity a JOIN product p ON p.id=a.product_id WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (a.title LIKE ? ESCAPE '!' OR p.name LIKE ? ESCAPE '!')");
            args.add(likePattern(keyword.trim())); args.add(likePattern(keyword.trim()));
        }
        if (category != null && !category.isBlank()) { sql.append(" AND p.category=?"); args.add(category.trim()); }
        Long n = jdbc.queryForObject(sql.toString(), Long.class, args.toArray());
        return n == null ? 0 : n;
    }
    public Optional<Activity> findActivity(long id) { return jdbc.query("SELECT * FROM group_activity WHERE id=?", ACTIVITY, id).stream().findFirst(); }
    public long insertActivity(long productId, String title, long groupPrice, int target, String dtype, long dvalue,
                               String crowd, String status, int stock, LocalDateTime startAt, LocalDateTime endAt) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(c -> { PreparedStatement ps = c.prepareStatement(
                "INSERT INTO group_activity(product_id,title,group_price,target_size,discount_type,discount_value,crowd_tag,status,start_at,end_at) VALUES(?,?,?,?,?,?,?,?,?,?)",
                Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, productId); ps.setString(2, title); ps.setLong(3, groupPrice); ps.setInt(4, target);
            ps.setString(5, dtype); ps.setLong(6, dvalue); ps.setString(7, crowd); ps.setString(8, status);
            ps.setTimestamp(9, startAt == null ? null : Timestamp.valueOf(startAt));
            ps.setTimestamp(10, endAt == null ? null : Timestamp.valueOf(endAt)); return ps; }, kh);
        long id = keyOf(kh);
        jdbc.update("INSERT INTO stock(activity_id,total_stock,available_stock) VALUES(?,?,?)", id, stock, stock);
        return id;
    }
    public int updateActivity(long id, String title, long groupPrice, int target, String dtype, long dvalue,
                              String crowd, String status, LocalDateTime startAt, LocalDateTime endAt) {
        return jdbc.update("UPDATE group_activity SET title=?,group_price=?,target_size=?,discount_type=?,discount_value=?,crowd_tag=?,status=?,start_at=?,end_at=? WHERE id=?",
                title, groupPrice, target, dtype, dvalue, crowd, status,
                startAt == null ? null : Timestamp.valueOf(startAt),
                endAt == null ? null : Timestamp.valueOf(endAt), id);
    }
    public int deleteActivity(long id) {
        jdbc.update("DELETE FROM stock WHERE activity_id=?", id);
        return jdbc.update("DELETE FROM group_activity WHERE id=?", id);
    }
    public Optional<Stock> findStock(long activityId) { return jdbc.query("SELECT * FROM stock WHERE activity_id=?", STOCK, activityId).stream().findFirst(); }
    public List<Stock> listStock() { return jdbc.query("SELECT * FROM stock ORDER BY activity_id", STOCK); }
    /** DB 最终校验：条件更新，可用库存足够才锁定 */
    public int lockStockDb(long activityId, int qty) {
        return jdbc.update("UPDATE stock SET available_stock=available_stock-?, locked_stock=locked_stock+? WHERE activity_id=? AND available_stock>=?",
                qty, qty, activityId, qty);
    }
    public int releaseStockDb(long activityId, int qty) {
        return jdbc.update("UPDATE stock SET available_stock=available_stock+?, locked_stock=locked_stock-? WHERE activity_id=? AND locked_stock>=?",
                qty, qty, activityId, qty);
    }
    public int soldStockDb(long activityId, int qty) {
        return jdbc.update("UPDATE stock SET locked_stock=locked_stock-?, sold_stock=sold_stock+? WHERE activity_id=? AND locked_stock>=?",
                qty, qty, activityId, qty);
    }
    public int refundStockDb(long activityId, int qty) {
        return jdbc.update("UPDATE stock SET available_stock=available_stock+?, sold_stock=sold_stock-? WHERE activity_id=? AND sold_stock>=?",
                qty, qty, activityId, qty);
    }
    public void addStock(long activityId, int qty) {
        jdbc.update("UPDATE stock SET total_stock=total_stock+?, available_stock=available_stock+? WHERE activity_id=?", qty, qty, activityId);
    }
    public void incrementJoined(long activityId, int delta) {
        jdbc.update("UPDATE group_activity SET joined_count=GREATEST(joined_count+?,0) WHERE id=?", delta, activityId);
    }
    public void setGroupStatusForActivity(long activityId, String gs) {
        jdbc.update("UPDATE trade_order SET group_status=? WHERE activity_id=? AND status IN ('LOCKED','PAID')", gs, activityId);
    }

    public long insertOrder(Order o) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(c -> { PreparedStatement ps = c.prepareStatement(
                "INSERT INTO trade_order(order_no,request_id,user_id,activity_id,product_id,quantity,original_amount,discount_amount,pay_amount,status,group_status,expire_at,receiver_name,receiver_phone,receiver_address) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, o.orderNo()); ps.setString(2, o.requestId()); ps.setLong(3, o.userId()); ps.setLong(4, o.activityId());
            ps.setLong(5, o.productId()); ps.setInt(6, o.quantity()); ps.setLong(7, o.originalAmount()); ps.setLong(8, o.discountAmount());
            ps.setLong(9, o.payAmount()); ps.setString(10, o.status()); ps.setString(11, o.groupStatus());
            ps.setTimestamp(12, Timestamp.valueOf(o.expireAt()));
            ps.setString(13, o.receiverName()); ps.setString(14, o.receiverPhone()); ps.setString(15, o.receiverAddress());
            return ps; }, kh);
        return keyOf(kh);
    }
    public Optional<Order> findOrderById(long id) { return jdbc.query("SELECT * FROM trade_order WHERE id=?", ORDER, id).stream().findFirst(); }
    public Optional<Order> findOrderByNo(String no) { return jdbc.query("SELECT * FROM trade_order WHERE order_no=?", ORDER, no).stream().findFirst(); }
    public Optional<Order> findOrderByRequestId(String rid) { return jdbc.query("SELECT * FROM trade_order WHERE request_id=?", ORDER, rid).stream().findFirst(); }
    public Optional<Order> findActiveOrder(long userId, long activityId) {
        return jdbc.query("SELECT * FROM trade_order WHERE user_id=? AND activity_id=? AND status IN ('LOCKED','PAID') ORDER BY id DESC",
                ORDER, userId, activityId).stream().findFirst();
    }
    public List<Order> listOrdersByUser(long userId) { return listOrdersByUser(userId, 0, Integer.MAX_VALUE); }
    public List<Order> listOrdersByUser(long userId, int offset, int limit) {
        return jdbc.query("SELECT * FROM trade_order WHERE user_id=? ORDER BY id DESC LIMIT ? OFFSET ?", ORDER, userId, limit, offset);
    }
    public long countOrdersByUser(long userId) {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM trade_order WHERE user_id=?", Long.class, userId);
        return n == null ? 0 : n;
    }
    public List<Order> listAllOrders() { return listAllOrders(0, Integer.MAX_VALUE); }
    public List<Order> listAllOrders(int offset, int limit) {
        return jdbc.query("SELECT * FROM trade_order ORDER BY id DESC LIMIT ? OFFSET ?", ORDER, limit, offset);
    }
    public long countAllOrders() {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM trade_order", Long.class);
        return n == null ? 0 : n;
    }
    public List<Order> findExpiredLocked(LocalDateTime now) {
        return jdbc.query("SELECT * FROM trade_order WHERE status='LOCKED' AND expire_at<=?", ORDER, Timestamp.valueOf(now));
    }
    /** 状态机条件更新：只有 from 状态才能流转到 to，天然幂等 */
    public int transitOrder(String orderNo, String from, String to, String payChannel) {
        return jdbc.update("UPDATE trade_order SET status=?, pay_channel=COALESCE(?,pay_channel), updated_at=CURRENT_TIMESTAMP WHERE order_no=? AND status=?",
                to, payChannel, orderNo, from);
    }
    public void insertEvent(String orderNo, String type, String detail) {
        jdbc.update("INSERT INTO order_event(order_no,event_type,detail) VALUES(?,?,?)", orderNo, type, detail);
    }
    public List<OrderEvent> listEvents(String orderNo) {
        return jdbc.query("SELECT * FROM order_event WHERE order_no=? ORDER BY id",
                (rs, i) -> new OrderEvent(rs.getLong("id"), rs.getString("order_no"), rs.getString("event_type"),
                        rs.getString("detail"), rs.getTimestamp("created_at").toLocalDateTime()), orderNo);
    }

    public void insertMessage(String messageId, String topic, String bizKey, String payload) {
        jdbc.update("INSERT INTO local_message(message_id,topic,biz_key,payload,status) VALUES(?,?,?,?,'PENDING')",
                messageId, topic, bizKey, payload);
    }
    public List<LocalMessage> findDispatchable(LocalDateTime now, int limit) {
        return jdbc.query("SELECT * FROM local_message WHERE status IN ('PENDING','FAILED') AND (next_retry_at IS NULL OR next_retry_at<=?) ORDER BY id LIMIT ?",
                MSG, Timestamp.valueOf(now), limit);
    }
    public Optional<LocalMessage> findMessage(String messageId) {
        return jdbc.query("SELECT * FROM local_message WHERE message_id=?", MSG, messageId).stream().findFirst();
    }
    public List<LocalMessage> listMessages() { return jdbc.query("SELECT * FROM local_message ORDER BY id DESC LIMIT 100", MSG); }
    public void markMessageSent(String messageId) {
        jdbc.update("UPDATE local_message SET status='SENT', updated_at=CURRENT_TIMESTAMP WHERE message_id=?", messageId);
    }
    public void markMessageFailed(String messageId, int retry, LocalDateTime nextRetry, boolean dead) {
        jdbc.update("UPDATE local_message SET status=?, retry_count=?, next_retry_at=?, updated_at=CURRENT_TIMESTAMP WHERE message_id=?",
                dead ? "DEAD" : "FAILED", retry, nextRetry == null ? null : Timestamp.valueOf(nextRetry), messageId);
    }
    public void resetMessageForReplay(String messageId) {
        jdbc.update("UPDATE local_message SET status='PENDING', retry_count=0, next_retry_at=NULL WHERE message_id=?", messageId);
        jdbc.update("DELETE FROM dead_letter WHERE message_id=?", messageId);
    }
    public boolean tryMarkConsumed(String messageId) {
        try {
            jdbc.update("INSERT INTO consumed_message(message_id) VALUES(?)", messageId);
            return true;
        } catch (org.springframework.dao.DuplicateKeyException e) {
            // 仅主键冲突视为重复消息；数据库断连等异常必须抛出，防止消息被误跳过导致丢失
            return false;
        }
    }
    public void unmarkConsumed(String messageId) { jdbc.update("DELETE FROM consumed_message WHERE message_id=?", messageId); }
    public void insertDeadLetter(String messageId, String topic, String payload, String reason) {
        jdbc.update("INSERT IGNORE INTO dead_letter(message_id,topic,payload,reason) VALUES(?,?,?,?)", messageId, topic, payload, reason);
    }
    public List<DeadLetter> listDeadLetters() {
        return jdbc.query("SELECT * FROM dead_letter ORDER BY id DESC",
                (rs, i) -> new DeadLetter(rs.getLong("id"), rs.getString("message_id"), rs.getString("topic"),
                        rs.getString("payload"), rs.getString("reason"), rs.getTimestamp("created_at").toLocalDateTime()));
    }

    private static final RowMapper<PaymentOrder> PAYMENT = (rs, i) -> new PaymentOrder(rs.getLong("id"),
            rs.getString("payment_no"), rs.getString("order_no"), rs.getLong("user_id"), rs.getString("channel"),
            rs.getLong("amount"), rs.getString("status"), rs.getString("channel_txn_no"),
            rs.getTimestamp("created_at").toLocalDateTime(),
            rs.getTimestamp("paid_at") == null ? null : rs.getTimestamp("paid_at").toLocalDateTime());
    public long insertPaymentOrder(String paymentNo, String orderNo, long userId, String channel, long amount) {
        KeyHolder kh = new GeneratedKeyHolder();
        jdbc.update(c -> { PreparedStatement ps = c.prepareStatement(
                "INSERT INTO payment_order(payment_no,order_no,user_id,channel,amount,status) VALUES(?,?,?,?,?,'CREATED')",
                Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, paymentNo); ps.setString(2, orderNo); ps.setLong(3, userId);
            ps.setString(4, channel); ps.setLong(5, amount); return ps; }, kh);
        return keyOf(kh);
    }
    public Optional<PaymentOrder> findPaymentByNo(String paymentNo) {
        return jdbc.query("SELECT * FROM payment_order WHERE payment_no=?", PAYMENT, paymentNo).stream().findFirst();
    }
    public List<PaymentOrder> listPaymentsByOrder(String orderNo) {
        return jdbc.query("SELECT * FROM payment_order WHERE order_no=? ORDER BY id", PAYMENT, orderNo);
    }
    /** 支付单状态机条件更新：只有 CREATED 能落账/失败/补偿，重复回调天然幂等。 */
    public int transitPayment(String paymentNo, String to, String channelTxnNo) {
        return jdbc.update("UPDATE payment_order SET status=?, channel_txn_no=COALESCE(?,channel_txn_no),"
                        + " paid_at=CASE WHEN ? IN ('PAID','COMPENSATED') THEN CURRENT_TIMESTAMP ELSE paid_at END,"
                        + " updated_at=CURRENT_TIMESTAMP WHERE payment_no=? AND status='CREATED'",
                to, channelTxnNo, to, paymentNo);
    }
    /** 关单后回调落账：支付单由 PAID 同步为 COMPENSATED（与订单退款补偿同事务）。 */
    public int markPaymentCompensated(String paymentNo) {
        return jdbc.update("UPDATE payment_order SET status='COMPENSATED', updated_at=CURRENT_TIMESTAMP"
                + " WHERE payment_no=? AND status='PAID'", paymentNo);
    }
    /** 订单退款后同步支付单状态（仅已落账的支付单）。 */
    public int markPaymentsRefunded(String orderNo) {
        return jdbc.update("UPDATE payment_order SET status='REFUNDED', updated_at=CURRENT_TIMESTAMP"
                + " WHERE order_no=? AND status='PAID'", orderNo);
    }

    // ---- 管理端指标聚合（真实查库） ----
    public java.util.Map<String, Long> countOrdersByStatus() { return countByStatus("trade_order"); }
    public java.util.Map<String, Long> countPaymentsByStatus() { return countByStatus("payment_order"); }
    public java.util.Map<String, Long> countMessagesByStatus() { return countByStatus("local_message"); }
    private static final java.util.Set<String> STATUS_TABLES =
            java.util.Set.of("trade_order", "payment_order", "local_message");
    private java.util.Map<String, Long> countByStatus(String table) {
        if (!STATUS_TABLES.contains(table)) throw new IllegalArgumentException("非法统计表名: " + table);
        java.util.Map<String, Long> m = new java.util.LinkedHashMap<>();
        jdbc.query("SELECT status, COUNT(*) AS n FROM " + table + " GROUP BY status",
                rs -> { m.put(rs.getString("status"), rs.getLong("n")); });
        return m;
    }
    public long countOrdersCreatedBetween(LocalDateTime from, LocalDateTime to) {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM trade_order WHERE created_at>=? AND created_at<?",
                Long.class, Timestamp.valueOf(from), Timestamp.valueOf(to));
        return n == null ? 0 : n;
    }
    public long countDeadLetters() {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM dead_letter", Long.class);
        return n == null ? 0 : n;
    }
}
