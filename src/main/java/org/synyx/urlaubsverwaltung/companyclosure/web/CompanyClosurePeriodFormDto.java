package org.synyx.urlaubsverwaltung.companyclosure.web;

import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosurePeriod;

import java.io.Serializable;
import java.time.DateTimeException;
import java.time.MonthDay;

/**
 * The period of a company closure as entered: day and month of its start and of its end.
 * <p>
 * Serializable, as a rejected form is kept in the session for the redirect back to the form.
 */
public class CompanyClosurePeriodFormDto implements Serializable {

    private Integer startDay;
    private Integer startMonth;
    private Integer endDay;
    private Integer endMonth;

    public CompanyClosurePeriodFormDto() {
        // used by data binding
    }

    public CompanyClosurePeriodFormDto(CompanyClosurePeriod period) {
        this.startDay = period.start().getDayOfMonth();
        this.startMonth = period.start().getMonthValue();
        this.endDay = period.end().getDayOfMonth();
        this.endMonth = period.end().getMonthValue();
    }

    public Integer getStartDay() {
        return startDay;
    }

    public void setStartDay(Integer startDay) {
        this.startDay = startDay;
    }

    public Integer getStartMonth() {
        return startMonth;
    }

    public void setStartMonth(Integer startMonth) {
        this.startMonth = startMonth;
    }

    public Integer getEndDay() {
        return endDay;
    }

    public void setEndDay(Integer endDay) {
        this.endDay = endDay;
    }

    public Integer getEndMonth() {
        return endMonth;
    }

    public void setEndMonth(Integer endMonth) {
        this.endMonth = endMonth;
    }

    /**
     * Errors that concern day and month of the start together are attached to this property.
     *
     * @return the start, {@code null} while day or month are missing or do not form an existing day
     */
    public MonthDay getStart() {
        return monthDayOf(startMonth, startDay);
    }

    /**
     * Errors that concern day and month of the end together are attached to this property.
     *
     * @return the end, {@code null} while day or month are missing or do not form an existing day
     */
    public MonthDay getEnd() {
        return monthDayOf(endMonth, endDay);
    }

    /**
     * @return the period, {@code null} while start or end are missing or do not exist
     */
    public CompanyClosurePeriod toPeriod() {
        final MonthDay start = getStart();
        final MonthDay end = getEnd();
        return start == null || end == null ? null : new CompanyClosurePeriod(start, end);
    }

    private static MonthDay monthDayOf(Integer month, Integer day) {
        if (day == null || month == null) {
            return null;
        }
        try {
            return MonthDay.of(month, day);
        } catch (DateTimeException _) {
            return null;
        }
    }
}
