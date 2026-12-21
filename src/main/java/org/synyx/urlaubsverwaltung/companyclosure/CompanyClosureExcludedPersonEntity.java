package org.synyx.urlaubsverwaltung.companyclosure;

import jakarta.annotation.Nullable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import org.synyx.urlaubsverwaltung.tenancy.tenant.AbstractTenantAwareEntity;

import java.time.LocalDate;
import java.util.Objects;

import static jakarta.persistence.GenerationType.SEQUENCE;

/**
 * A person a company closure does not apply to from one day on, see {@link CompanyClosureExclusion}.
 */
@Entity(name = "company_closure_excluded_person")
public class CompanyClosureExcludedPersonEntity extends AbstractTenantAwareEntity {

    @Id
    @Column(name = "id", unique = true, nullable = false, updatable = false)
    @GeneratedValue(strategy = SEQUENCE, generator = "company_closure_excluded_person_generator")
    @SequenceGenerator(name = "company_closure_excluded_person_generator", sequenceName = "company_closure_excluded_person_id_seq", allocationSize = 1)
    private Long id;

    @Column(name = "company_closure_id", nullable = false)
    private Long companyClosureId;

    @Column(name = "person_id", nullable = false)
    private Long personId;

    @Column(name = "excluded_from", nullable = false)
    private LocalDate excludedFrom;

    @Nullable
    @Column(name = "excluded_until")
    private LocalDate excludedUntil;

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

    public LocalDate getExcludedFrom() {
        return excludedFrom;
    }

    public void setExcludedFrom(LocalDate excludedFrom) {
        this.excludedFrom = excludedFrom;
    }

    @Nullable
    public LocalDate getExcludedUntil() {
        return excludedUntil;
    }

    public void setExcludedUntil(@Nullable LocalDate excludedUntil) {
        this.excludedUntil = excludedUntil;
    }

    @Override
    public String toString() {
        return "CompanyClosureExcludedPersonEntity{" +
            "id=" + id +
            ", companyClosureId=" + companyClosureId +
            ", personId=" + personId +
            ", excludedFrom=" + excludedFrom +
            ", excludedUntil=" + excludedUntil +
            '}';
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        final CompanyClosureExcludedPersonEntity that = (CompanyClosureExcludedPersonEntity) o;
        return null != this.getId() && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
