package org.synyx.urlaubsverwaltung.reporting;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.synyx.urlaubsverwaltung.SingleTenantTestContainersBase;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.department.Department;
import org.synyx.urlaubsverwaltung.department.DepartmentService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.synyx.urlaubsverwaltung.person.Role.BOSS;
import static org.synyx.urlaubsverwaltung.person.Role.DEPARTMENT_HEAD;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

@SpringBootTest
@Transactional
class ReportingPersonServiceIT extends SingleTenantTestContainersBase {

    private static final DateRange MARCH_2026 = new DateRange(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31));

    @Autowired
    private ReportingPersonService sut;

    @Autowired
    private PersonService personService;

    @Autowired
    private DepartmentService departmentService;

    @Autowired
    private EntityManager entityManager;

    @Test
    void absenceReportingPersonsOfAPeriodAreThePersonsActiveOnAtLeastOneOfItsDays() {

        final Person office = personService.create("office", "Office", "Person", "office@example.org", List.of(), List.of(USER, OFFICE));
        final Person leftOnTheFirstDay = personService.create("left-first-day", "Left", "OnTheFirstDay", "left-first-day@example.org");
        final Person leftTheDayBefore = personService.create("left-day-before", "Left", "TheDayBefore", "left-day-before@example.org");
        final Person joinedOnTheLastDay = personService.create("joined-last-day", "Joined", "OnTheLastDay", "joined-last-day@example.org");
        final Person joinedTheDayAfter = personService.create("joined-day-after", "Joined", "TheDayAfter", "joined-day-after@example.org");

        givenActivePeriod(leftOnTheFirstDay, "2020-01-01T00:00:00Z", "2026-03-01T00:00:01Z");
        givenActivePeriod(leftTheDayBefore, "2020-01-01T00:00:00Z", "2026-03-01T00:00:00Z");
        givenActivePeriod(joinedOnTheLastDay, "2026-03-31T23:59:59Z", null);
        givenActivePeriod(joinedTheDayAfter, "2026-04-01T00:00:00Z", null);

        final List<Person> persons = sut.getAbsenceReportingPersons(office, MARCH_2026);

        assertThat(persons)
            .contains(leftOnTheFirstDay, joinedOnTheLastDay)
            .doesNotContain(leftTheDayBefore, joinedTheDayAfter);
    }

    @Test
    void bossWhoIsDepartmentHeadWithoutSickNoteViewGetsOnlyTheMembersOfTheirDepartmentForSickNotes() {

        final Person bossAndDepartmentHead = personService.create("boss-head", "Boss", "Head", "boss-head@example.org", List.of(), List.of(USER, BOSS, DEPARTMENT_HEAD));
        final Person memberOfTheirDepartment = personService.create("member-own", "Member", "Own", "member-own@example.org");
        final Person memberOfAnotherDepartment = personService.create("member-other", "Member", "Other", "member-other@example.org");

        givenDepartment("Their department", List.of(memberOfTheirDepartment), List.of(bossAndDepartmentHead));
        givenDepartment("Another department", List.of(memberOfAnotherDepartment), List.of());

        final Year thisYear = Year.now();
        final DateRange period = new DateRange(thisYear.atDay(1), thisYear.atMonth(12).atEndOfMonth());

        final List<Person> persons = sut.getSickNoteReportingPersons(bossAndDepartmentHead, period);

        assertThat(persons)
            .contains(memberOfTheirDepartment)
            .doesNotContain(memberOfAnotherDepartment);
    }

    @Test
    void departmentHeadGetsTodaysMembersOfTheirDepartmentAlsoForAYearBeforeTheyJoined() {

        final Person departmentHead = personService.create("head", "Department", "Head", "head@example.org", List.of(), List.of(USER, DEPARTMENT_HEAD));
        final Person member = personService.create("member", "Member", "SinceToday", "member@example.org");

        givenDepartment("Founded today", List.of(member), List.of(departmentHead));
        givenActivePeriod(member, "2020-01-01T00:00:00Z", null);

        final Year lastYear = Year.now().minusYears(1);
        final DateRange period = new DateRange(lastYear.atDay(1), lastYear.atMonth(12).atEndOfMonth());

        final List<Person> persons = sut.getAbsenceReportingPersons(departmentHead, period);

        assertThat(persons).containsExactly(member);
    }

    private void givenDepartment(String name, List<Person> members, List<Person> departmentHeads) {
        final Department department = new Department();
        department.setName(name);
        department.setMembers(members);
        department.setDepartmentHeads(departmentHeads);
        departmentService.create(department);
    }

    private void givenActivePeriod(Person person, String validFrom, String validTo) {
        entityManager.flush();
        entityManager.createQuery("UPDATE person_active_period p SET p.validFrom = :validFrom, p.validTo = :validTo WHERE p.personId = :personId")
            .setParameter("validFrom", Instant.parse(validFrom))
            .setParameter("validTo", validTo == null ? null : Instant.parse(validTo))
            .setParameter("personId", person.getId())
            .executeUpdate();
        entityManager.clear();
    }
}
