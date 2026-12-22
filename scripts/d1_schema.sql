-- Schema SQL Cloudflare D1 pour BiblioBF
-- A coller dans Cloudflare Dashboard -> Storage & Databases -> D1 -> Console (optionnel: le Worker cree aussi ces tables automatiquement).

CREATE TABLE IF NOT EXISTS users (
  id TEXT PRIMARY KEY,
  email TEXT NOT NULL DEFAULT '',
  email_lower TEXT NOT NULL DEFAULT '',
  full_name TEXT NOT NULL,
  full_name_lower TEXT NOT NULL,
  full_name_norm TEXT NOT NULL,
  full_name_tokens_sorted TEXT NOT NULL,
  password_hash TEXT NOT NULL DEFAULT '',
  grade_level TEXT NOT NULL DEFAULT '3e',
  school_name TEXT NOT NULL DEFAULT '',
  city TEXT NOT NULL DEFAULT 'Ouagadougou',
  series_or_option TEXT NOT NULL DEFAULT 'Enseignement General',
  preferred_subjects TEXT NOT NULL DEFAULT '',
  reading_goal_pages_per_week INTEGER NOT NULL DEFAULT 30,
  secret_question TEXT NOT NULL DEFAULT '',
  secret_answer_hash TEXT NOT NULL DEFAULT '',
  role TEXT NOT NULL DEFAULT 'USER',
  is_verified INTEGER NOT NULL DEFAULT 1,
  is_profile_completed INTEGER NOT NULL DEFAULT 1,
  photo_url TEXT NOT NULL DEFAULT '',
  auth_uid TEXT NOT NULL DEFAULT '',
  created_at INTEGER NOT NULL DEFAULT 0,
  updated_at INTEGER NOT NULL DEFAULT 0,
  total_xp INTEGER NOT NULL DEFAULT 0,
  current_level INTEGER NOT NULL DEFAULT 1,
  active_streak_days INTEGER NOT NULL DEFAULT 0,
  reading_time_minutes INTEGER NOT NULL DEFAULT 0,
  documents_read_count INTEGER NOT NULL DEFAULT 0,
  documents_downloaded_count INTEGER NOT NULL DEFAULT 0,
  documents_published_count INTEGER NOT NULL DEFAULT 0,
  pages_read_count INTEGER NOT NULL DEFAULT 0,
  quizzes_completed INTEGER NOT NULL DEFAULT 0,
  flashcards_mastered INTEGER NOT NULL DEFAULT 0,
  shares_count INTEGER NOT NULL DEFAULT 0,
  coris_balance INTEGER NOT NULL DEFAULT 10,
  favorite_doc_ids_json TEXT NOT NULL DEFAULT '[]',
  reading_progress_json TEXT NOT NULL DEFAULT '[]',
  daily_activity_json TEXT NOT NULL DEFAULT '{}'
);

CREATE INDEX IF NOT EXISTS idx_users_email_lower ON users(email_lower);
CREATE INDEX IF NOT EXISTS idx_users_name_lower ON users(full_name_lower);
CREATE INDEX IF NOT EXISTS idx_users_name_norm ON users(full_name_norm);
CREATE INDEX IF NOT EXISTS idx_users_tokens_sorted ON users(full_name_tokens_sorted);

CREATE TABLE IF NOT EXISTS ai_config (
  id TEXT PRIMARY KEY,
  api_keys_json TEXT NOT NULL DEFAULT '[]',
  disabled_keys_json TEXT NOT NULL DEFAULT '[]',
  remote_config_url TEXT NOT NULL DEFAULT '',
  updated_by TEXT NOT NULL DEFAULT '',
  updated_at INTEGER NOT NULL DEFAULT 0
);

INSERT OR IGNORE INTO ai_config (id, api_keys_json, disabled_keys_json, remote_config_url, updated_by, updated_at)
VALUES ('default', '[]', '[]', '', 'system', 0);

CREATE TABLE IF NOT EXISTS app_meta (
  id TEXT PRIMARY KEY,
  payload_json TEXT NOT NULL DEFAULT '{}',
  updated_at INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS comments (
  id TEXT PRIMARY KEY,
  doc_id TEXT NOT NULL,
  user_id TEXT NOT NULL DEFAULT 'user',
  user_name TEXT NOT NULL DEFAULT 'Eleve',
  user_grade TEXT NOT NULL DEFAULT '',
  text TEXT NOT NULL,
  parent_id TEXT,
  reply_to_user_name TEXT,
  created_at_millis INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_comments_doc_id ON comments(doc_id);
CREATE INDEX IF NOT EXISTS idx_comments_created ON comments(created_at_millis);

CREATE TABLE IF NOT EXISTS notifications (
  id TEXT PRIMARY KEY,
  target_type TEXT NOT NULL DEFAULT 'ALL',
  target_grade TEXT,
  target_user_id TEXT,
  title TEXT NOT NULL,
  message TEXT NOT NULL DEFAULT '',
  category TEXT NOT NULL DEFAULT 'SYSTEM',
  target_doc_id TEXT,
  created_at INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_notifications_created ON notifications(created_at);

CREATE TABLE IF NOT EXISTS reading_sessions (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL,
  doc_id TEXT NOT NULL,
  page_number INTEGER NOT NULL DEFAULT 0,
  total_pages INTEGER NOT NULL DEFAULT 1,
  duration_seconds INTEGER NOT NULL DEFAULT 0,
  updated_at INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_reading_sessions_user ON reading_sessions(user_id);

CREATE TABLE IF NOT EXISTS app_errors (
  id TEXT PRIMARY KEY,
  category TEXT NOT NULL DEFAULT 'NETWORK',
  title TEXT NOT NULL,
  details TEXT NOT NULL DEFAULT '',
  doc_id TEXT NOT NULL DEFAULT '',
  doc_title TEXT NOT NULL DEFAULT '',
  screen TEXT NOT NULL DEFAULT '',
  app_version TEXT NOT NULL DEFAULT '',
  device_brand TEXT NOT NULL DEFAULT '',
  device_model TEXT NOT NULL DEFAULT '',
  android_version TEXT NOT NULL DEFAULT '',
  user_id TEXT NOT NULL DEFAULT '',
  user_name TEXT NOT NULL DEFAULT '',
  user_grade TEXT NOT NULL DEFAULT '',
  status TEXT NOT NULL DEFAULT 'OPEN',
  occurrences INTEGER NOT NULL DEFAULT 1,
  created_at INTEGER NOT NULL DEFAULT 0,
  updated_at INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_app_errors_updated ON app_errors(updated_at);

