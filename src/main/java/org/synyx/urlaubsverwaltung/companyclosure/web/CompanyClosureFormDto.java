package org.synyx.urlaubsverwaltung.companyclosure.web;

import jakarta.annotation.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.util.StringUtils;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureEntry;
import org.synyx.urlaubsverwaltung.companyclosure.CompanyClosureVersion;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.PersonId;

import java.io.Serializable;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static java.util.Locale.forLanguageTag;
import static java.util.Optional.ofNullable;
import static java.util.stream.Collectors.toSet;
import static org.springframework.util.StringUtils.hasText;
import static org.synyx.urlaubsverwaltung.util.DateAndTimeFormat.DD_MM_YYYY;
import static org.synyx.urlaubsverwaltung.util.DateAndTimeFormat.D_M_YY;
import static org.synyx.urlaubsverwaltung.util.DateAndTimeFormat.D_M_YYYY;
import static org.synyx.urlaubsverwaltung.util.DateAndTimeFormat.ISO_DATE;

/**
 * A new company closure, or the changes of an existing one, which is identified by the url.
 * <p>
 * Serializable, as a rejected form is kept in the session for the redirect back to the form.
 */
public class CompanyClosureFormDto implements Serializable {

    /**
     * one name per supported language in the order of {@link org.synyx.urlaubsverwaltung.settings.SupportedLanguages}
     */
    private List<CompanyClosureNameFormDto> names = new ArrayList<>();
    /**
     * period, day length and "valid from" of a new closure, or of a new version of an existing one. For an existing
     * closure period and day length start with the ones valid today and "valid from" empty, see {@link #hasNewVersion}.
     */
    private CompanyClosurePeriodFormDto period = new CompanyClosurePeriodFormDto();
    private DayLength dayLength;
    @Nullable
    private Long vacationTypeId;
    @DateTimeFormat(pattern = DD_MM_YYYY, fallbackPatterns = {D_M_YY, D_M_YYYY, ISO_DATE})
    private LocalDate validFrom;
    /**
     * the versions of an existing closure day that have not started yet, the latest first
     */
    private List<CompanyClosureVersionFormDto> versions = new ArrayList<>();
    /**
     * ids of the persons the closure does not apply to: from its start for a new closure, from today on for a change
     */
    private List<Long> excludedPersons = new ArrayList<>();

    public CompanyClosurePeriodFormDto getPeriod() {
        return period;
    }

    public void setPeriod(CompanyClosurePeriodFormDto period) {
        this.period = period;
    }

    public List<CompanyClosureNameFormDto> getNames() {
        return names;
    }

    public void setNames(List<CompanyClosureNameFormDto> names) {
        this.names = names;
    }

    /**
     * @return the names by language, without the blank ones
     */
    public Map<Locale, String> getNameByLocale() {
        final Map<Locale, String> nameByLocale = new HashMap<>();
        for (CompanyClosureNameFormDto name : names) {
            if (name.getLocale() != null && hasText(name.getName())) {
                nameByLocale.put(name.getLocale(), name.getName());
            }
        }
        return nameByLocale;
    }

    /**
     * @return the name for the locale or its language (e.g. "de" for "de_DE"), the first given name otherwise
     */
    public String nameFor(Locale locale) {
        final Map<Locale, String> nameByLocale = getNameByLocale();
        return ofNullable(nameByLocale.get(locale))
            .or(() -> ofNullable(nameByLocale.get(forLanguageTag(locale.getLanguage()))))
            .or(() -> names.stream().map(CompanyClosureNameFormDto::getName).filter(StringUtils::hasText).findFirst())
            .orElse("");
    }

    public DayLength getDayLength() {
        return dayLength;
    }

    public void setDayLength(DayLength dayLength) {
        this.dayLength = dayLength;
    }

    @Nullable
    public Long getVacationTypeId() {
        return vacationTypeId;
    }

    public void setVacationTypeId(@Nullable Long vacationTypeId) {
        this.vacationTypeId = vacationTypeId;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public void setValidFrom(LocalDate validFrom) {
        this.validFrom = validFrom;
    }

    public String getValidFromIsoValue() {
        return validFrom == null ? "" : validFrom.format(DateTimeFormatter.ISO_DATE);
    }

    public List<CompanyClosureVersionFormDto> getVersions() {
        return versions;
    }

    public void setVersions(List<CompanyClosureVersionFormDto> versions) {
        this.versions = versions;
    }

    public List<Long> getExcludedPersons() {
        return excludedPersons;
    }

    public void setExcludedPersons(List<Long> excludedPersons) {
        this.excludedPersons = excludedPersons;
    }

    /**
     * @return the persons the closure does not apply to, without duplicates
     */
    public Set<PersonId> excludedPersonIds() {
        return excludedPersons.stream()
            .filter(Objects::nonNull)
            .map(PersonId::new)
            .collect(toSet());
    }

    /**
     * @return the new closure or the new version as entered, its period {@code null} while it is incomplete
     */
    public CompanyClosureVersion toNewVersion() {
        return new CompanyClosureVersion(period.toPeriod(), dayLength, validFrom, vacationTypeId);
    }

    /**
     * @param entry the stored closure, the form starts with its period, day length and absence type valid today
     * @return whether a new version is entered, i.e. "valid from" is given or another period, day length or absence
     * type is chosen
     */
    public boolean hasNewVersion(CompanyClosureEntry entry, LocalDate today) {
        return validFrom != null
            || (dayLength != null && dayLength != entry.dayLengthAt(today))
            || !Objects.equals(vacationTypeId, entry.vacationTypeIdAt(today).orElse(null))
            || !entry.periodAt(today).equals(period.toPeriod());
    }

    /**
     * @param entry the stored closure
     * @return the versions that differ from the stored ones, by the date they started from when the form was shown
     */
    public Map<LocalDate, CompanyClosureVersion> changesByOldValidFrom(CompanyClosureEntry entry) {
        final Map<LocalDate, CompanyClosureVersion> changes = new LinkedHashMap<>();
        for (CompanyClosureVersionFormDto version : versions) {
            if (entry.versionAt(version.getOriginalValidFrom()).filter(version::isChanged).isPresent()) {
                changes.put(version.getOriginalValidFrom(), version.toVersion());
            }
        }
        return changes;
    }
}
