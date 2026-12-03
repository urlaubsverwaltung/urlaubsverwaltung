package org.synyx.urlaubsverwaltung.companyclosure.application;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

interface CompanyClosureExceptionRepository extends JpaRepository<CompanyClosureExceptionEntity, Long> {

    List<CompanyClosureExceptionEntity> findByCompanyClosureIdAndOccurrenceYearGreaterThanEqual(Long companyClosureId, int occurrenceYear);

    List<CompanyClosureExceptionEntity> findByOccurrenceYearGreaterThanEqual(int occurrenceYear);
}
