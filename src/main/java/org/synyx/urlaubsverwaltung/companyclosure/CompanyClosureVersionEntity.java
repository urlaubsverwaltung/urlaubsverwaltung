package org.synyx.urlaubsverwaltung.companyclosure;

import jakarta.annotation.Nullable;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.SequenceGenerator;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.tenancy.tenant.AbstractTenantAwareEntity;

import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.Objects;

import static jakarta.persistence.EnumType.STRING;
import static jakarta.persistence.GenerationType.SEQUENCE;

/**
 * The yearly recurring period of a company closure and the closed portion of its days, valid from the given date on
 * (or for all years if {@code validFrom} is {@code null}).
 */
@Entity(name = "company_closure_version")
public class CompanyClosureVersionEntity extends AbstractTenantAwareEntity {

    @Id
    @Column(name = "id", unique = true, nullable = false, updatable = false)
    @GeneratedValue(strategy = SEQUENCE, generator = "company_closure_version_generator")
    @SequenceGenerator(name = "company_closure_version_generator", sequenceName = "company_closure_version_id_seq", allocationSize = 1)
    private Long id;

    @Column(name = "company_closure_id", nullable = false)
    private Long companyClosureId;

    @Column(name = "start_month", nullable = false)
    private int startMonth;

    @Column(name = "start_day_of_month", nullable = false)
    private int startDayOfMonth;

    @Column(name = "end_month", nullable = false)
    private int endMonth;

    @Column(name = "end_day_of_month", nullable = false)
    private int endDayOfMonth;

    @Enumerated(STRING)
    @Column(name = "day_length", nullable = false)
    private DayLength dayLength;

    @Nullable
    @Column(name = "valid_from")
    private LocalDate validFrom;

    @Nullable
    @Column(name = "vacation_type_id")
    private Long vacationTypeId;

    /**
     * The last change by a person, {@code null} for rows nobody changed yet, e.g. the defaults or the ones migrated
     * from the settings. Keeps only the last change until the whole history is recorded.
     */
    @Nullable
    @Column(name = "last_modified_at")
    private Instant lastModifiedAt;

    @Nullable
    @ManyToOne
    @JoinColumn(name = "last_modified_by")
    private Person lastModifiedBy;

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

    public CompanyClosurePeriod getPeriod() {
        return new CompanyClosurePeriod(MonthDay.of(startMonth, startDayOfMonth), MonthDay.of(endMonth, endDayOfMonth));
    }

    public void setPeriod(CompanyClosurePeriod period) {
        this.startMonth = period.start().getMonthValue();
        this.startDayOfMonth = period.start().getDayOfMonth();
        this.endMonth = period.end().getMonthValue();
        this.endDayOfMonth = period.end().getDayOfMonth();
    }

    public DayLength getDayLength() {
        return dayLength;
    }

    public void setDayLength(DayLength dayLength) {
        this.dayLength = dayLength;
    }

    @Nullable
    public LocalDate getValidFrom() {
        return validFrom;
    }

    public void setValidFrom(@Nullable LocalDate validFrom) {
        this.validFrom = validFrom;
    }

    @Nullable
    public Long getVacationTypeId() {
        return vacationTypeId;
    }

    public void setVacationTypeId(@Nullable Long vacationTypeId) {
        this.vacationTypeId = vacationTypeId;
    }

    @Nullable
    public Instant getLastModifiedAt() {
        return lastModifiedAt;
    }

    public void setLastModifiedAt(@Nullable Instant lastModifiedAt) {
        this.lastModifiedAt = lastModifiedAt;
    }

    @Nullable
    public Person getLastModifiedBy() {
        return lastModifiedBy;
    }

    public void setLastModifiedBy(@Nullable Person lastModifiedBy) {
        this.lastModifiedBy = lastModifiedBy;
    }

    @Override
    public String toString() {
        return "CompanyClosureVersionEntity{" +
            "id=" + id +
            ", companyClosureId=" + companyClosureId +
            ", start=" + startDayOfMonth + "." + startMonth + "." +
            ", end=" + endDayOfMonth + "." + endMonth + "." +
            ", dayLength=" + dayLength +
            ", validFrom=" + validFrom +
            ", vacationTypeId=" + vacationTypeId +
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
        final CompanyClosureVersionEntity that = (CompanyClosureVersionEntity) o;
        return null != this.getId() && Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
