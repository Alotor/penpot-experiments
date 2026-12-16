-- One row per person and emoji on a comment
CREATE TABLE reaction (
  comment_id uuid NOT NULL REFERENCES comment(id) ON DELETE CASCADE,
  profile_id uuid NOT NULL REFERENCES profile(id) ON DELETE CASCADE,
  emoji text NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (comment_id, profile_id, emoji)
);

CREATE INDEX reaction__profile_id__idx ON reaction (profile_id);
