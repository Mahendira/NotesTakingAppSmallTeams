ALTER TABLE notes ADD COLUMN visibility VARCHAR(16) NOT NULL DEFAULT 'PRIVATE';
ALTER TABLE notes ADD COLUMN team_id UUID;
ALTER TABLE notes ADD COLUMN team_permission VARCHAR(16);

ALTER TABLE notes
    ADD CONSTRAINT fk_notes_team FOREIGN KEY (team_id) REFERENCES teams (id) ON DELETE SET NULL;

CREATE TABLE note_shares (
    id UUID PRIMARY KEY,
    note_id UUID NOT NULL,
    shared_with_user_id UUID NOT NULL,
    permission VARCHAR(16) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_note_shares_note FOREIGN KEY (note_id) REFERENCES notes (id) ON DELETE CASCADE,
    CONSTRAINT fk_note_shares_user FOREIGN KEY (shared_with_user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT uq_note_shares_note_user UNIQUE (note_id, shared_with_user_id)
);

CREATE INDEX idx_notes_team_visibility ON notes (team_id, visibility);
CREATE INDEX idx_note_shares_user_note ON note_shares (shared_with_user_id, note_id);
