-- 1.3.1 苍穹外卖 Agent 业务表结构（兼容 MySQL 8 与 H2 MySQL 模式）

CREATE TABLE IF NOT EXISTS category (
    id BIGINT PRIMARY KEY,
    name VARCHAR(64) NOT NULL,
    sort INT DEFAULT 0,
    status INT NOT NULL DEFAULT 1
);

CREATE TABLE IF NOT EXISTS dish (
    id BIGINT PRIMARY KEY,
    name VARCHAR(64) NOT NULL,
    category_id BIGINT NOT NULL,
    price DECIMAL(10, 2) NOT NULL,
    spicy_level VARCHAR(16) NOT NULL,
    description VARCHAR(255),
    status INT NOT NULL DEFAULT 1,
    monthly_sales INT NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS orders (
    id BIGINT PRIMARY KEY,
    order_no VARCHAR(64) NOT NULL UNIQUE,
    user_id BIGINT NOT NULL,
    status INT NOT NULL,
    amount DECIMAL(10, 2) NOT NULL,
    address VARCHAR(255) NOT NULL,
    remark VARCHAR(255),
    create_time DATETIME NOT NULL,
    estimated_delivery_time VARCHAR(64)
);

CREATE TABLE IF NOT EXISTS order_detail (
    id BIGINT PRIMARY KEY,
    order_id BIGINT NOT NULL,
    dish_id BIGINT NOT NULL,
    dish_name VARCHAR(64) NOT NULL,
    quantity INT NOT NULL,
    unit_price DECIMAL(10, 2) NOT NULL
);
