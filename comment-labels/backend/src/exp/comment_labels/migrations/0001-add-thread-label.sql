-- The label of a comment thread, set when it is created
CREATE TABLE thread_label (
  thread_id uuid PRIMARY KEY REFERENCES comment_thread(id) ON DELETE CASCADE,
  label text NOT NULL CHECK (label IN ('question', 'to-do')),
  created_at timestamptz NOT NULL DEFAULT now()
);
