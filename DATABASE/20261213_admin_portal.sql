-- Kammari Admin Portal migration for an EXISTING database.
-- BACK UP DATABASE FIRST. Run this file once on the existing kammari_cafe database.
-- For a fresh installation, import ../kammari_cafe.sql instead; do not run both.

ALTER TABLE users
  ADD COLUMN username VARCHAR(80) NULL AFTER full_name,
  ADD COLUMN is_active TINYINT(1) NOT NULL DEFAULT 1 AFTER role,
  ADD COLUMN is_primary_admin TINYINT(1) NOT NULL DEFAULT 0 AFTER is_active,
  ADD COLUMN created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  ADD COLUMN updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP;

-- Generate a temporary unique username for any other legacy user, then normalize the existing owner account.
UPDATE users
SET username = CONCAT('admin', id)
WHERE username IS NULL OR TRIM(username) = '';

UPDATE users SET role = 'ADMIN' WHERE role = 'OWNER';

UPDATE users
SET username = 'admin',
    role = 'ADMIN',
    is_active = 1,
    is_primary_admin = 1
WHERE id = 3;

ALTER TABLE users
  MODIFY COLUMN username VARCHAR(80) NOT NULL,
  ADD UNIQUE KEY uq_users_username (username);

ALTER TABLE menu_categories
  ADD COLUMN group_type ENUM('makanan','minuman') NOT NULL DEFAULT 'makanan' AFTER slug;

UPDATE menu_categories
SET group_type = CASE
  WHEN slug IN ('signature','tea-based','coffee-based','milk-based','menu-seasonal') THEN 'minuman'
  ELSE 'makanan'
END;

CREATE TABLE password_reset_tokens (
  id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  user_id BIGINT UNSIGNED NOT NULL,
  token_hash CHAR(64) NOT NULL,
  expires_at DATETIME NOT NULL,
  used_at DATETIME DEFAULT NULL,
  created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uq_password_reset_token_hash (token_hash),
  KEY idx_password_reset_user (user_id),
  CONSTRAINT fk_password_reset_user
    FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
