CREATE TABLE IF NOT EXISTS app_user (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  username VARCHAR(64) NOT NULL UNIQUE,
  password_hash VARCHAR(255) NOT NULL,
  nickname VARCHAR(64) NOT NULL,
  role VARCHAR(16) NOT NULL DEFAULT 'USER',
  crowd_tag VARCHAR(32) NOT NULL DEFAULT 'NORMAL',
  status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
  token_version INT NOT NULL DEFAULT 0,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS product (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  name VARCHAR(128) NOT NULL,
  description VARCHAR(512),
  image_url VARCHAR(512),
  category VARCHAR(32) NOT NULL DEFAULT '综合',
  original_price BIGINT NOT NULL,
  sales_count INT NOT NULL DEFAULT 0,
  status VARCHAR(16) NOT NULL DEFAULT 'ON_SALE',
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_product_category (category)
);
CREATE TABLE IF NOT EXISTS group_activity (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  product_id BIGINT NOT NULL,
  title VARCHAR(128) NOT NULL,
  group_price BIGINT NOT NULL,
  target_size INT NOT NULL,
  joined_count INT NOT NULL DEFAULT 0,
  discount_type VARCHAR(32) NOT NULL DEFAULT 'GROUP_PRICE',
  discount_value BIGINT NOT NULL DEFAULT 0,
  crowd_tag VARCHAR(32) NOT NULL DEFAULT 'ALL',
  status VARCHAR(16) NOT NULL DEFAULT 'OPEN',
  start_at TIMESTAMP NULL,
  end_at TIMESTAMP NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_activity_product (product_id),
  KEY idx_activity_status_end (status, end_at)
);
CREATE TABLE IF NOT EXISTS stock (
  activity_id BIGINT PRIMARY KEY,
  total_stock INT NOT NULL,
  available_stock INT NOT NULL,
  locked_stock INT NOT NULL DEFAULT 0,
  sold_stock INT NOT NULL DEFAULT 0
);
CREATE TABLE IF NOT EXISTS trade_order (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  order_no VARCHAR(64) NOT NULL UNIQUE,
  request_id VARCHAR(64) NOT NULL UNIQUE,
  user_id BIGINT NOT NULL,
  activity_id BIGINT NOT NULL,
  product_id BIGINT NOT NULL,
  quantity INT NOT NULL,
  original_amount BIGINT NOT NULL,
  discount_amount BIGINT NOT NULL,
  pay_amount BIGINT NOT NULL,
  status VARCHAR(32) NOT NULL,
  group_status VARCHAR(32) NOT NULL DEFAULT 'FORMING',
  pay_channel VARCHAR(32),
  receiver_name VARCHAR(64),
  receiver_phone VARCHAR(32),
  receiver_address VARCHAR(255),
  expire_at TIMESTAMP NOT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_order_user_status (user_id, status, id),
  KEY idx_order_activity (activity_id),
  KEY idx_order_status_expire (status, expire_at),
  KEY idx_order_created_at (created_at)
);
CREATE TABLE IF NOT EXISTS local_message (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  message_id VARCHAR(64) NOT NULL UNIQUE,
  topic VARCHAR(64) NOT NULL,
  biz_key VARCHAR(64) NOT NULL,
  payload VARCHAR(2048) NOT NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  retry_count INT NOT NULL DEFAULT 0,
  next_retry_at TIMESTAMP NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_message_status_retry (status, next_retry_at),
  KEY idx_message_biz_key (biz_key)
);
CREATE TABLE IF NOT EXISTS consumed_message (
  message_id VARCHAR(64) PRIMARY KEY,
  consumed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS dead_letter (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  message_id VARCHAR(64) NOT NULL UNIQUE,
  topic VARCHAR(64) NOT NULL,
  payload VARCHAR(2048) NOT NULL,
  reason VARCHAR(512),
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE IF NOT EXISTS order_event (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  order_no VARCHAR(64) NOT NULL,
  event_type VARCHAR(64) NOT NULL,
  detail VARCHAR(512),
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_event_order_no (order_no, id)
);
CREATE TABLE IF NOT EXISTS payment_order (
  id BIGINT AUTO_INCREMENT PRIMARY KEY,
  payment_no VARCHAR(64) NOT NULL UNIQUE,
  order_no VARCHAR(64) NOT NULL,
  user_id BIGINT NOT NULL,
  channel VARCHAR(32) NOT NULL,
  amount BIGINT NOT NULL,
  status VARCHAR(32) NOT NULL DEFAULT 'CREATED',
  channel_txn_no VARCHAR(64),
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  paid_at TIMESTAMP NULL,
  updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_payment_order_no (order_no),
  KEY idx_payment_user_status (user_id, status),
  KEY idx_payment_status_created (status, created_at)
);
