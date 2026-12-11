package org.synyx.urlaubsverwaltung.sicknote.statistics;

import org.springframework.stereotype.Service;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.reporting.ReportingPersonService;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNotePermissionEvaluator;

import java.time.LocalDate;
import java.util.List;

import static java.util.Collections.emptyList;
import static org.synyx.urlaubsverwaltung.person.Role.DEPARTMENT_HEAD;
import static org.synyx.urlaubsverwaltung.person.Role.SECOND_STAGE_AUTHORITY;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_REPORT_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_VIEW;

@Service
class SickNoteRelevantPersonsService {

    private final SickNotePermissionEvaluator sickNotePermissionEvaluator;
    private final ReportingPersonService reportingPersonService;

    SickNoteRelevantPersonsService(
        SickNotePermissionEvaluator sickNotePermissionEvaluator,
        ReportingPersonService reportingPersonService
    ) {
        this.sickNotePermissionEvaluator = sickNotePermissionEvaluator;
        this.reportingPersonService = reportingPersonService;
    }

    List<Person> getStatisticRelevantPersons(LocalDate from, LocalDate to, Person person) {

        if (sickNotePermissionEvaluator.isAllowedToViewSickNotesOfAllPersons(person) || person.hasAnyRole(DEPARTMENT_HEAD, SECOND_STAGE_AUTHORITY, SICK_NOTE_REPORT_VIEW)) {
            return reportingPersonService.getSickNoteReportingPersons(person, new DateRange(from, to));
        }

        if (person.hasRole(SICK_NOTE_VIEW)) {
            return List.of(person);
        }

        return emptyList();
    }
}
