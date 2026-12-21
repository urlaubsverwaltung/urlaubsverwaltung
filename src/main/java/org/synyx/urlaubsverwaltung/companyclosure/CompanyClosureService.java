package org.synyx.urlaubsverwaltung.companyclosure;

import org.jspecify.annotations.Nullable;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonId;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public interface CompanyClosureService {

    /**
     * The closures of the company, regardless of the persons excluded from them. Ask with the persons for the days that
     * are closed for a person, see {@link #getCompanyClosures(Collection, LocalDate, LocalDate)}.
     *
     * @param from start of the range, inclusive
     * @param to   end of the range, inclusive
     * @return one entry per date in the range with a closure that is not {@link DayLength#ZERO}, sorted by date
     * @throws IllegalArgumentException if the range is too long, see {@code DateLimits#requireCalculableDuration}
     */
    List<CompanyClosure> getCompanyClosures(LocalDate from, LocalDate to);

    /**
     * @param personIds the persons to ask for
     * @param from      start of the range, inclusive
     * @param to        end of the range, inclusive
     * @return per given person one entry per date in the range with a closure that is not {@link DayLength#ZERO} and
     * the person is not excluded from at the date, sorted by date. Every given person is a key, with an empty list if
     * no day is closed for the person.
     * @throws IllegalArgumentException if the range is too long, see {@code DateLimits#requireCalculableDuration}
     */
    Map<PersonId, List<CompanyClosure>> getCompanyClosures(Collection<PersonId> personIds, LocalDate from, LocalDate to);

    /**
     * @return the closed days of one person, see {@link #getCompanyClosures(Collection, LocalDate, LocalDate)}
     */
    List<CompanyClosure> getCompanyClosures(PersonId personId, LocalDate from, LocalDate to);

    /**
     * Changes versions, adds a version and renames an existing company closure in one transaction, so either all
     * changes are saved or none of them.
     *
     * @param id                    identifies the closure
     * @param changesByOldValidFrom the changed versions by the date they started from so far, empty to change none.
     *                              They are changed all at once, so their dates may be moved past each other. Versions
     *                              starting in the current year or later can be changed, also the ones that have
     *                              started already: this changes closure days in the past.
     * @param newVersion            the version to add, {@code null} to add none. A half day only for a single day
     *                              period, valid from not before the start of the current year.
     * @param names                 the new names, {@code null} to keep the names. Names are not versioned, the new
     *                              names apply to all years. They replace all names of the closure, also the
     *                              translations of a closure provided by the application. At least one of them not
     *                              blank, blank names are not stored, these languages show a generic name.
     * @param excludedPersonIds     the persons to exclude from today on, {@code null} to keep the excluded persons. Persons
     *                              no longer given are excluded until yesterday, see
     *                              {@link CompanyClosureExclusion#withSelection}.
     * @param modifier              person who changes the closure
     * @throws IllegalArgumentException if there is no closure with the id, a version to change does not exist or
     *                                  starts before the current year, a version would start before the current year,
     *                                  two versions would start at the same date, a period starts or ends on 29.02.,
     *                                  a half day is given for a period of several days, all names are blank or the
     *                                  resulting closure would overlap another one, or a version that has started
     *                                  would lose its absence type or get one that is not of the category holiday
     */
    void updateCompanyClosure(Long id, Map<LocalDate, CompanyClosureVersion> changesByOldValidFrom,
                              @Nullable CompanyClosureVersion newVersion, @Nullable Map<Locale, String> names,
                              @Nullable Set<PersonId> excludedPersonIds, Person modifier);

    /**
     * @return all company closures sorted by the start of the period valid today, from 01.01. to 31.12. The versions
     * of each closure are sorted by {@code validFrom} ascending: the initial version without {@code validFrom} first,
     * the latest version last. See {@link CompanyClosureEntry#versions()}.
     */
    List<CompanyClosureEntry> getCompanyClosureEntries();

    /**
     * @param id   identifies the closure
     * @param date a date the version is valid at
     * @return the person who changed the version of the closure valid at the date last, empty if nobody changed it,
     * e.g. a default, or there is no version at the date
     */
    Optional<Person> lastModifierOfVersionAt(Long id, LocalDate date);

    /**
     * Locks the closures until the end of the current transaction, a concurrent transaction locking one of them waits
     * until then. Lets syncs of the applications of the closures run one after another.
     *
     * @param ids identifies the closures, unknown ids are ignored
     */
    void lockCompanyClosures(Collection<Long> ids);

    /**
     * Creates a new yearly recurring company closure.
     *
     * @param period    days of the closure, neither starting nor ending on 29.02. since it does not exist every year
     * @param names     name of the closure per language, at least one of them not blank. Blank names are not stored,
     *                  these languages show a generic name.
     * @param dayLength closed portion of each day, a half day only for a single day period
     * @param validFrom first date the closure applies to, not before the start of the current year
     * @param vacationTypeId id of the absence type the days are given as vacation with, {@code null} for closed days
     * @param excludedPersonIds the persons the closure does not apply to, from validFrom on
     * @param creator   person who creates the closure
     * @return the id of the new closure
     * @throws IllegalArgumentException if validFrom lies before the current year, the period starts or ends on 29.02.,
     *                                  a half day is given for a period of several days, all names are blank or the
     *                                  closure would overlap another one
     */
    Long createCompanyClosure(CompanyClosurePeriod period, Map<Locale, String> names, DayLength dayLength, LocalDate validFrom,
                              @Nullable Long vacationTypeId, Set<PersonId> excludedPersonIds, Person creator);
}
