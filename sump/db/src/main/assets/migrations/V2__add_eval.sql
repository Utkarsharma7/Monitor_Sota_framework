-- SUMP Database Schema V2 — Add evaluation results table
-- Stores post-run quality metrics (perplexity, MMLU accuracy, etc.)

CREATE TABLE IF NOT EXISTS eval_results (
    eval_id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    run_id TEXT NOT NULL,
    eval_name TEXT NOT NULL,
    score REAL NOT NULL,
    score_unit TEXT NOT NULL,
    config_json TEXT NOT NULL DEFAULT '{}',
    FOREIGN KEY (run_id) REFERENCES runs(run_id) ON DELETE CASCADE
);

CREATE INDEX idx_eval_results_run_id ON eval_results(run_id);
CREATE INDEX idx_eval_results_eval_name ON eval_results(eval_name);
