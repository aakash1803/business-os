package com.businessos.dashboard;

import com.businessos.lead.Lead;
import com.businessos.lead.LeadActivity;
import java.sql.Date;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Totals worked out in the database, so a large history stays cheap to read. */
interface DashboardRepository extends Repository<Lead, UUID> {

    interface StageCount {
        String getName();

        String getCategory();

        long getCount();
    }

    interface CallCount {
        Date getDay();

        long getCount();
    }

    @Query(value = """
            SELECT s.name AS name, s.category AS category, COUNT(*) AS count
            FROM lead l JOIN lead_status s ON s.id = l.status_id
            WHERE l.tenant_id = :tenantId
            GROUP BY s.id, s.name, s.category, s.position
            ORDER BY s.position
            """, nativeQuery = true)
    List<StageCount> leadStages(@Param("tenantId") UUID tenantId);

    @Query("""
            SELECT COUNT(l) FROM Lead l
            WHERE l.tenantId = :tenantId AND l.createdAt >= :from AND l.createdAt < :to
            """)
    long leadsAdded(
            @Param("tenantId") UUID tenantId,
            @Param("from") Instant from,
            @Param("to") Instant to);

    /** {@code userId} empty means everyone. */
    @Query(value = """
            SELECT CAST(a.created_at AT TIME ZONE :zone AS date) AS day, COUNT(*) AS count
            FROM lead_activity a
            WHERE a.tenant_id = :tenantId AND a.type = 'CALL' AND a.created_at >= :from
              AND (:userId = '' OR CAST(a.created_by AS text) = :userId)
            GROUP BY 1
            ORDER BY 1
            """, nativeQuery = true)
    List<CallCount> callsPerDay(
            @Param("tenantId") UUID tenantId,
            @Param("userId") String userId,
            @Param("zone") String zone,
            @Param("from") Instant from);

    @Query("""
            SELECT a FROM LeadActivity a
            WHERE a.tenantId = :tenantId
            ORDER BY a.createdAt DESC
            LIMIT 8
            """)
    List<LeadActivity> recentActivity(@Param("tenantId") UUID tenantId);
}
