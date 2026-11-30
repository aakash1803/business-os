-- Generic multi-tenant business operating configuration schema for Business OS.
-- Stores wall-clock operating schedules, multiple shifts, weekly holidays, and date exceptions
-- interpreted in each tenant's existing tenant_configuration.timezone.
-- Note: created_by and updated_by store actor UUIDs (AppUser.id or SYSTEM_ACTOR_ID sentinel)
-- without foreign key constraints referencing app_user(id), matching V2-V4 conventions.

CREATE TABLE operating_day_schedule (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    day_of_week VARCHAR(16) NOT NULL,
    is_working_day BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_operating_day_schedule PRIMARY KEY (id),
    CONSTRAINT fk_operating_day_schedule_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT uk_operating_day_schedule_tenant_day UNIQUE (tenant_id, day_of_week),
    CONSTRAINT uk_operating_day_schedule_tenant_id_id UNIQUE (tenant_id, id),
    CONSTRAINT chk_operating_day_schedule_day CHECK (
        day_of_week IN ('MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY')
    )
);

CREATE TABLE operating_shift (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    day_schedule_id UUID NOT NULL,
    shift_index INTEGER NOT NULL,
    label VARCHAR(64),
    open_time TIME NOT NULL,
    close_time TIME NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_operating_shift PRIMARY KEY (id),
    CONSTRAINT fk_operating_shift_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT fk_operating_shift_day_schedule FOREIGN KEY (tenant_id, day_schedule_id)
        REFERENCES operating_day_schedule (tenant_id, id),
    CONSTRAINT uk_operating_shift_day_index UNIQUE (tenant_id, day_schedule_id, shift_index),
    CONSTRAINT chk_operating_shift_index CHECK (shift_index >= 0),
    CONSTRAINT chk_operating_shift_times CHECK (open_time < close_time)
);

CREATE INDEX idx_operating_shift_tenant_day_schedule
    ON operating_shift (tenant_id, day_schedule_id, shift_index);

CREATE TABLE operating_schedule_exception (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    exception_date DATE NOT NULL,
    exception_type VARCHAR(32) NOT NULL,
    reason VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_operating_schedule_exception PRIMARY KEY (id),
    CONSTRAINT fk_operating_schedule_exception_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT uk_operating_exception_tenant_date UNIQUE (tenant_id, exception_date),
    CONSTRAINT uk_operating_exception_tenant_id_id UNIQUE (tenant_id, id),
    CONSTRAINT chk_operating_exception_type CHECK (exception_type IN ('CLOSED', 'MODIFIED_HOURS'))
);

CREATE INDEX idx_operating_exception_tenant_date
    ON operating_schedule_exception (tenant_id, exception_date);

CREATE TABLE operating_exception_shift (
    id UUID NOT NULL,
    tenant_id UUID NOT NULL,
    exception_id UUID NOT NULL,
    shift_index INTEGER NOT NULL,
    label VARCHAR(64),
    open_time TIME NOT NULL,
    close_time TIME NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    created_by UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by UUID NOT NULL,
    CONSTRAINT pk_operating_exception_shift PRIMARY KEY (id),
    CONSTRAINT fk_operating_exception_shift_tenant FOREIGN KEY (tenant_id) REFERENCES tenant (id),
    CONSTRAINT fk_operating_exception_shift_exception FOREIGN KEY (tenant_id, exception_id)
        REFERENCES operating_schedule_exception (tenant_id, id),
    CONSTRAINT uk_operating_exception_shift_index UNIQUE (tenant_id, exception_id, shift_index),
    CONSTRAINT chk_operating_exception_shift_index CHECK (shift_index >= 0),
    CONSTRAINT chk_operating_exception_shift_times CHECK (open_time < close_time)
);

CREATE INDEX idx_operating_exception_shift_tenant_exception
    ON operating_exception_shift (tenant_id, exception_id, shift_index);
