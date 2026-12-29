CREATE TABLE attendance (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    membership_id UUID NOT NULL,
    work_date DATE NOT NULL,
    check_in_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    check_out_at TIMESTAMP(6) WITH TIME ZONE,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_attendance PRIMARY KEY (id),
    CONSTRAINT fk_attendance_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT fk_attendance_membership FOREIGN KEY (membership_id) REFERENCES tenant_membership (id),
    -- One check-in per person per day.
    CONSTRAINT uk_attendance_membership_date UNIQUE (membership_id, work_date)
);

CREATE INDEX idx_attendance_tenant_date ON attendance (tenant_id, work_date);
