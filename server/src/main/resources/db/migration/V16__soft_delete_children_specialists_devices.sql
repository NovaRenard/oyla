-- Deleting a child, specialist or tablet hides it from the centre for good while keeping the
-- lesson history that references it intact (sessions and lesson_participants use RESTRICT).
ALTER TABLE children ADD COLUMN deleted_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE specialists ADD COLUMN deleted_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE devices ADD COLUMN deleted_at TIMESTAMP WITH TIME ZONE;

CREATE INDEX idx_children_center_visible ON children(center_id, status) WHERE deleted_at IS NULL;
CREATE INDEX idx_specialists_center_visible ON specialists(center_id, status) WHERE deleted_at IS NULL;
CREATE INDEX idx_devices_center_visible ON devices(center_id) WHERE deleted_at IS NULL;
