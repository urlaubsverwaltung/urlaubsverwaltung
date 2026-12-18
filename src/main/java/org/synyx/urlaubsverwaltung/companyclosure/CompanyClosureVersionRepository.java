package org.synyx.urlaubsverwaltung.companyclosure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

interface CompanyClosureVersionRepository extends JpaRepository<CompanyClosureVersionEntity, Long> {

    List<CompanyClosureVersionEntity> findByLastModifiedById(Long lastModifiedById);
}
