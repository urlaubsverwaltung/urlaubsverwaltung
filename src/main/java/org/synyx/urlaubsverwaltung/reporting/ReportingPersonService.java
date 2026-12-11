package org.synyx.urlaubsverwaltung.reporting;

import org.springframework.data.domain.Page;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonPageable;
import org.synyx.urlaubsverwaltung.person.Role;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNotePermissionEvaluator;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Resolves the persons a signed-in person may evaluate in the absence reporting of a period, e.g. in statistics and
 * CSV exports.
 *
 * <p>
 * A person counts for a period when one of their active periods overlaps it, so a person who left during the period
 * is included although inactive today.
 */
public interface ReportingPersonService {

    /**
     * Returns the persons whose absences the signed-in person may evaluate for the given period.
     *
     * <p>
     * Office, boss and a person with {@link Role#APPLICATION_REPORT_VIEW} evaluate every person, a department head or
     * second stage authority the members of their departments.
     *
     * @param signedInUser person requesting the reporting
     * @param period       period of the reporting
     * @return persons active in the period that the signed-in person may evaluate, empty if none
     */
    List<Person> getAbsenceReportingPersons(Person signedInUser, DateRange period);

    /**
     * Returns a page of the persons of {@link #getAbsenceReportingPersons(Person, DateRange)} whose name contains the
     * query, sorted as the pageable requests.
     *
     * @param signedInUser person requesting the reporting
     * @param period       period of the reporting
     * @param pageable     page and sort of persons
     * @param query        part of the name to match, ignoring case, empty for every person
     * @return the requested page of persons
     */
    Page<Person> getAbsenceReportingPersons(Person signedInUser, DateRange period, PersonPageable pageable, String query);

    /**
     * Returns the persons whose sick notes the signed-in person may evaluate for the given period.
     *
     * <p>
     * Every person is evaluated by a person with {@link Role#SICK_NOTE_REPORT_VIEW} and by whom
     * {@link SickNotePermissionEvaluator#isAllowedToViewSickNotesOfAllPersons} allows, a department head or second stage
     * authority evaluates the members of their departments.
     *
     * @param signedInUser person requesting the reporting
     * @param period       period of the reporting
     * @return persons active in the period that the signed-in person may evaluate, empty if none
     */
    List<Person> getSickNoteReportingPersons(Person signedInUser, DateRange period);

    /**
     * Returns a page of the persons of {@link #getSickNoteReportingPersons(Person, DateRange)} whose name contains the
     * query, sorted as the pageable requests.
     *
     * @param signedInUser person requesting the reporting
     * @param period       period of the reporting
     * @param pageable     page and sort of persons
     * @param query        part of the name to match, ignoring case, empty for every person
     * @return the requested page of persons
     */
    Page<Person> getSickNoteReportingPersons(Person signedInUser, DateRange period, PersonPageable pageable, String query);

    /**
     * The ids of the given reporting persons whose overview the signed-in user may open. The reporting permissions
     * list every person, but open only the overview of the user and of the persons the user may access otherwise,
     * e.g. as department head.
     *
     * @param signedInUser     the person who reads the reporting
     * @param reportingPersons persons the reporting lists to the signed-in user
     * @return ids of the persons whose overview the signed-in user may open
     */
    Set<Long> getIdsOfPersonsWithOverview(Person signedInUser, Collection<Person> reportingPersons);
}
