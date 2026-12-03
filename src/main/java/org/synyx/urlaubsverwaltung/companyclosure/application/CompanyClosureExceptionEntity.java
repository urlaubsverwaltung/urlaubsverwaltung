package org.synyx.urlaubsverwaltung.companyclosure.application;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import org.synyx.urlaubsverwaltung.tenancy.tenant.AbstractTenantAwareEntity;

import static jakarta.persistence.GenerationType.SEQUENCE;

/**
 * A person who gets no applications for one occurrence of a company closure, because the office cancelled one of them.
 */
@Entity(name = "company_closure_exception")
public class CompanyClosureExceptionEntity extends AbstractTenantAwareEntity {

    @Id
    @Column(name = "id", unique = true, nullable = false, updatable = false)
    @GeneratedValue(strategy = SEQUENCE, generator = "company_closure_exception_generator")
    @SequenceGenerator(name = "company_closure_exception_generator", sequenceName = "company_closure_exception_id_seq", allocationSize = 1)
    private Long id;

    @Column(name = "company_closure_id", nullable = false)
    private Long companyClosureId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    /**
     * The year the occurrence started in, see {@code CompanyClosureEntry#occurrenceYear}.
     */
    @Column(name = "occurrence_year", nullable = false)
    private int occurrenceYear;

    /**
     * The cancelled application the exception was made with.
     */
    @Column(name = "application_id", nullable = false)
    private Long applicationId;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getCompanyClosureId() {
        return companyClosureId;
    }

    public void setCompanyClosureId(Long companyClosureId) {
        this.companyClosureId = companyClosureId;
    }

    public Long getPersonId() {
        return personId;
    }

    public void setPersonId(Long personId) {
        this.personId = personId;
    }

    public int getOccurrenceYear() {
        return occurrenceYear;
    }

    public void setOccurrenceYear(int occurrenceYear) {
        this.occurrenceYear = occurrenceYear;
    }

    public Long getApplicationId() {
        return applicationId;
    }

    public void setApplicationId(Long applicationId) {
        this.applicationId = applicationId;
    }
}
