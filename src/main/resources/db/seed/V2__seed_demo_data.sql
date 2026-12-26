-- 种子数据：账号密码以 BCrypt 哈希存储（admin/admin123、user/user123、vip/user123）。
-- 活动起止时间以初始化时刻为基准用 TIMESTAMPADD 相对生成（H2 MySQL 模式与 MySQL 8 均支持），
-- 保证每次全新部署时活动都处于有效期内；joined_count 为当前拼团已参团人数，
-- stock.sold_stock / product.sales_count 为历史累计销量，三者口径不同但互不矛盾。
INSERT IGNORE INTO app_user(id,username,password_hash,nickname,role,crowd_tag) VALUES
(1,'admin','$2a$12$YOqe4jTct3NpI0xWMZhH4.YfRLmdEFNS8Dz3kGhBDQrSqMI/UdTwC','系统管理员','ADMIN','ALL'),
(2,'user','$2a$12$ltVdZn7LMZYd2E42wq1g8Os/.awJJYdrT.e6Nl32A7Zq/D5W2cQOi','林小满','USER','NEW_USER'),
(3,'vip','$2a$12$.Ejs18UOU8ydD4CLimw4.OED6FEdhfi/v.ADp9CEuOpfS4zTAUWqW','周子航','USER','VIP');
INSERT IGNORE INTO product(id,name,description,image_url,category,original_price,sales_count,status) VALUES
(1,'无线降噪耳机 Pro','主动降噪、40 小时续航、蓝牙 5.3，通勤与办公都合适','/images/headphone.webp','数码',59900,3421,'ON_SALE'),
(2,'机械键盘 K87','热插拔轴体、PBT 键帽、三模连接，码字游戏两不误','/images/keyboard.webp','数码',39900,2186,'ON_SALE'),
(3,'便携榨汁杯','USB 充电、六叶刀头、随行杯设计，宿舍健身必备','/images/cup.webp','家居',12900,5630,'ON_SALE'),
(4,'人体工学椅','腰托可调、透气网布、久坐不累','/images/chair.webp','家居',89900,864,'ON_SALE'),
(5,'智能手表 S2','血氧心率监测、AMOLED 屏、14 天续航','/images/watch.webp','数码',129900,1975,'ON_SALE'),
(6,'通勤双肩包','15.6 寸电脑仓、防泼水面料、独立鞋仓','/images/backpack.webp','服饰',25900,3012,'ON_SALE'),
(7,'护眼台灯','无频闪、五档调光、45 分钟定时休息提醒','/images/lamp.webp','家居',19900,4218,'ON_SALE'),
(8,'电热水壶 1.8L','304 不锈钢、快速沸腾、自动断电防干烧','/images/kettle.webp','家居',16900,4987,'ON_SALE'),
(9,'轻量跑鞋','飞织鞋面、EVA 缓震中底，单只仅 218 克','/images/shoes.webp','服饰',49900,2764,'ON_SALE'),
(10,'修护精华液 30ml','二裂酵母发酵产物、熬夜修护、敏感肌可用','/images/skincare.webp','美妆',32900,1893,'ON_SALE'),
(11,'积木拼搭套装','1200+ 颗粒、兼容主流积木、附分步图纸','/images/toy.webp','玩具',15900,3650,'ON_SALE'),
(12,'每日坚果礼盒 750g','7 种坚果果干、30 袋独立包装、非油炸','/images/food.webp','食品',9900,8920,'ON_SALE');
INSERT IGNORE INTO group_activity(id,product_id,title,group_price,target_size,joined_count,discount_type,discount_value,crowd_tag,status,start_at,end_at) VALUES
(1,1,'耳机 3 人团 · 新人专享',45900,3,2,'PERCENT_OFF',10,'NEW_USER','OPEN',TIMESTAMPADD(HOUR,-6,CURRENT_TIMESTAMP),TIMESTAMPADD(HOUR,26,CURRENT_TIMESTAMP)),
(2,2,'键盘 2 人团 · 直降立减',32900,2,1,'FIXED_OFF',2000,'ALL','OPEN',TIMESTAMPADD(HOUR,-10,CURRENT_TIMESTAMP),TIMESTAMPADD(HOUR,49,CURRENT_TIMESTAMP)),
(3,3,'榨汁杯 5 人团 · 拼团价',8900,5,3,'GROUP_PRICE',0,'ALL','OPEN',TIMESTAMPADD(HOUR,-4,CURRENT_TIMESTAMP),TIMESTAMPADD(HOUR,8,CURRENT_TIMESTAMP)),
(4,4,'工学椅 VIP 专享团',74900,2,1,'PERCENT_OFF',5,'VIP','OPEN',TIMESTAMPADD(HOUR,-12,CURRENT_TIMESTAMP),TIMESTAMPADD(HOUR,72,CURRENT_TIMESTAMP)),
(5,5,'智能手表 3 人团 · 直降 50 元',99900,3,2,'FIXED_OFF',5000,'ALL','OPEN',TIMESTAMPADD(HOUR,-8,CURRENT_TIMESTAMP),TIMESTAMPADD(HOUR,31,CURRENT_TIMESTAMP)),
(6,6,'双肩包 4 人团 · 拼团价',18900,4,3,'GROUP_PRICE',0,'ALL','OPEN',TIMESTAMPADD(HOUR,-20,CURRENT_TIMESTAMP),TIMESTAMPADD(HOUR,55,CURRENT_TIMESTAMP)),
(7,7,'台灯 3 人团 · 再享 9 折',13900,3,1,'PERCENT_OFF',10,'ALL','OPEN',TIMESTAMPADD(HOUR,-3,CURRENT_TIMESTAMP),TIMESTAMPADD(HOUR,19,CURRENT_TIMESTAMP)),
(8,8,'电热水壶 5 人团 · 直降 10 元',11900,5,4,'FIXED_OFF',1000,'ALL','OPEN',TIMESTAMPADD(HOUR,-16,CURRENT_TIMESTAMP),TIMESTAMPADD(HOUR,96,CURRENT_TIMESTAMP)),
(9,9,'跑鞋 3 人团 · 拼团价',36900,3,2,'GROUP_PRICE',0,'ALL','OPEN',TIMESTAMPADD(HOUR,-9,CURRENT_TIMESTAMP),TIMESTAMPADD(HOUR,43,CURRENT_TIMESTAMP)),
(10,10,'精华液 VIP 2 人团 · 再享 9 折',23900,2,1,'PERCENT_OFF',10,'VIP','OPEN',TIMESTAMPADD(HOUR,-5,CURRENT_TIMESTAMP),TIMESTAMPADD(HOUR,14,CURRENT_TIMESTAMP)),
(11,11,'积木 5 人团 · 亲子益智专场',10900,5,5,'GROUP_PRICE',0,'ALL','OPEN',TIMESTAMPADD(HOUR,-30,CURRENT_TIMESTAMP),TIMESTAMPADD(HOUR,120,CURRENT_TIMESTAMP)),
(12,12,'坚果礼盒 3 人团 · 零食囤货节',6990,3,3,'FIXED_OFF',500,'ALL','OPEN',TIMESTAMPADD(HOUR,-14,CURRENT_TIMESTAMP),TIMESTAMPADD(HOUR,67,CURRENT_TIMESTAMP));
-- 库存等式：available_stock + locked_stock + sold_stock = total_stock
INSERT IGNORE INTO stock(activity_id,total_stock,available_stock,locked_stock,sold_stock) VALUES
(1,500,214,0,286),(2,300,127,0,173),(3,800,288,0,512),(4,120,73,0,47),
(5,260,122,0,138),(6,450,186,0,264),(7,600,211,0,389),(8,700,259,0,441),
(9,380,179,0,201),(10,320,164,0,156),(11,540,213,0,327),(12,1000,316,0,684);
