-- People may check in and out several times a day, but can have only one check-in open at a time.
ALTER TABLE attendance DROP CONSTRAINT uk_attendance_membership_date;

CREATE INDEX idx_attendance_membership_check_in ON attendance (membership_id, check_in_at);

CREATE UNIQUE INDEX uk_attendance_open_session ON attendance (membership_id, work_date)
    WHERE check_out_at IS NULL;
