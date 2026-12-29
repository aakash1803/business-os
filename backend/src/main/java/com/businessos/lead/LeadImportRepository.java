package com.businessos.lead;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LeadImportRepository extends JpaRepository<LeadImport, UUID> {}
