ALTER TABLE game
    ADD COLUMN opening_eval_cp INTEGER,
    ADD COLUMN opening_eval_depth SMALLINT,
    ADD COLUMN opening_eval_analyzed_at TIMESTAMPTZ;

CREATE INDEX idx_game_pending_opening_eval
    ON game (player_id)
    WHERE opening_eval_analyzed_at IS NULL;
