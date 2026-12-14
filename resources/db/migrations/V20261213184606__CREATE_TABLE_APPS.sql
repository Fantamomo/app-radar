CREATE TABLE IF NOT EXISTS apps (id VARCHAR(20) PRIMARY KEY, "name" VARCHAR(100) NOT NULL, lower_name VARCHAR(100) NOT NULL, bot_user_id VARCHAR(20) NULL, icon_url VARCHAR(200) NULL, installed BOOLEAN NULL, first_seen_at TIMESTAMP NOT NULL, updated_at TIMESTAMP NOT NULL);
CREATE INDEX apps_name ON apps ("name");
CREATE INDEX apps_lower_name ON apps (lower_name);
ALTER TABLE apps ADD CONSTRAINT apps_bot_user_id_unique UNIQUE (bot_user_id);