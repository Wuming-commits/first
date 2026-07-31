CREATE TABLE IF NOT EXISTS users (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  username VARCHAR(100) NOT NULL UNIQUE,
  display_name VARCHAR(200) NOT NULL,
  role VARCHAR(40) NOT NULL,
  created_at DATETIME(6) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS instruments (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  code VARCHAR(100) NOT NULL UNIQUE,
  name VARCHAR(200) NOT NULL,
  instrument_type VARCHAR(100) NOT NULL,
  parser_key VARCHAR(100) NOT NULL,
  status VARCHAR(40) NOT NULL,
  created_at DATETIME(6) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS samples (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  sample_code VARCHAR(100) NOT NULL UNIQUE,
  name VARCHAR(200) NOT NULL,
  description VARCHAR(1000),
  created_at DATETIME(6) NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS raw_files (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  instrument_id BIGINT NOT NULL,
  sample_id BIGINT NOT NULL,
  original_name VARCHAR(255) NOT NULL,
  storage_path VARCHAR(1000) NOT NULL,
  sha256 CHAR(64) NOT NULL,
  duplicate_of_file_id BIGINT NULL,
  encoding VARCHAR(40),
  row_count INT NOT NULL,
  status VARCHAR(60) NOT NULL,
  error_message VARCHAR(2000),
  created_by VARCHAR(100) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_raw_files_instrument FOREIGN KEY (instrument_id) REFERENCES instruments(id),
  CONSTRAINT fk_raw_files_sample FOREIGN KEY (sample_id) REFERENCES samples(id),
  CONSTRAINT fk_raw_files_duplicate FOREIGN KEY (duplicate_of_file_id) REFERENCES raw_files(id),
  INDEX idx_raw_files_sha256 (sha256)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS parsed_records (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  file_id BIGINT NOT NULL,
  record_index INT NOT NULL,
  raw_json JSON NOT NULL,
  normalized_json JSON NOT NULL,
  validation_json JSON NOT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_parsed_records_file FOREIGN KEY (file_id) REFERENCES raw_files(id),
  INDEX idx_parsed_records_file (file_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS processing_templates (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  instrument_id BIGINT NOT NULL,
  method_name VARCHAR(100) NOT NULL,
  template_code VARCHAR(100) NOT NULL,
  current_version_id BIGINT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_processing_templates_instrument FOREIGN KEY (instrument_id) REFERENCES instruments(id),
  UNIQUE KEY uq_processing_template (instrument_id, method_name, template_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS template_versions (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  template_id BIGINT NOT NULL,
  version_no INT NOT NULL,
  content_json JSON NOT NULL,
  change_note VARCHAR(1000),
  created_by VARCHAR(100) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_template_versions_template FOREIGN KEY (template_id) REFERENCES processing_templates(id),
  UNIQUE KEY uq_template_version (template_id, version_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS processing_tasks (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  file_id BIGINT NOT NULL,
  template_version_id BIGINT NOT NULL,
  parameters_json JSON NOT NULL,
  status VARCHAR(60) NOT NULL,
  created_by VARCHAR(100) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_processing_tasks_file FOREIGN KEY (file_id) REFERENCES raw_files(id),
  CONSTRAINT fk_processing_tasks_template_version FOREIGN KEY (template_version_id) REFERENCES template_versions(id),
  INDEX idx_processing_tasks_file (file_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS processing_results (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  task_id BIGINT NOT NULL,
  version_no INT NOT NULL,
  result_json JSON NOT NULL,
  status VARCHAR(60) NOT NULL,
  created_by VARCHAR(100) NOT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_processing_results_task FOREIGN KEY (task_id) REFERENCES processing_tasks(id),
  INDEX idx_processing_results_task (task_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS review_records (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  result_id BIGINT NOT NULL,
  reviewer VARCHAR(100) NOT NULL,
  decision VARCHAR(40) NOT NULL,
  comment VARCHAR(1000),
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_review_records_result FOREIGN KEY (result_id) REFERENCES processing_results(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS audit_logs (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NULL,
  actor VARCHAR(100) NOT NULL,
  action VARCHAR(120) NOT NULL,
  entity_type VARCHAR(120) NOT NULL,
  entity_id BIGINT NULL,
  detail_json JSON NOT NULL,
  created_at DATETIME(6) NOT NULL,
  CONSTRAINT fk_audit_logs_user FOREIGN KEY (user_id) REFERENCES users(id),
  INDEX idx_audit_entity (entity_type, entity_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
