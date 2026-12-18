package org.synyx.urlaubsverwaltung.companyclosure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

interface CompanyClosureExcludedPersonRepository extends JpaRepository<CompanyClosureExcludedPersonEntity, Long> {

    List<CompanyClosureExcludedPersonEntity> findByCompanyClosureId(Long companyClosureId);
}
