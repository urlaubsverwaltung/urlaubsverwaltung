package org.synyx.urlaubsverwaltung.person;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.synyx.urlaubsverwaltung.SingleTenantTestContainersBase;
import org.synyx.urlaubsverwaltung.absence.DateRange;
import org.synyx.urlaubsverwaltung.application.application.Application;
import org.synyx.urlaubsverwaltung.application.application.ApplicationService;
import org.synyx.urlaubsverwaltung.application.application.HolidayReplacementEntity;
import org.synyx.urlaubsverwaltung.application.comment.ApplicationCommentAction;
import org.synyx.urlaubsverwaltung.application.comment.ApplicationCommentService;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationType;
import org.synyx.urlaubsverwaltung.application.vacationtype.VacationTypeService;
import org.synyx.urlaubsverwaltung.department.Department;
import org.synyx.urlaubsverwaltung.department.DepartmentService;
import org.synyx.urlaubsverwaltung.overtime.Overtime;
import org.synyx.urlaubsverwaltung.overtime.OvertimeService;
import org.synyx.urlaubsverwaltung.period.DayLength;
import org.synyx.urlaubsverwaltung.person.basedata.PersonBasedata;
import org.synyx.urlaubsverwaltung.person.basedata.PersonBasedataService;
import org.synyx.urlaubsverwaltung.sicknote.comment.SickNoteCommentAction;
import org.synyx.urlaubsverwaltung.sicknote.comment.SickNoteCommentService;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNote;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNoteService;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.synyx.urlaubsverwaltung.person.MailNotification.NOTIFICATION_EMAIL_APPLICATION_ALLOWED;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

@SpringBootTest
@Transactional
class PersonServiceIT extends SingleTenantTestContainersBase {

    @Autowired
    private PersonService personService;
    @Autowired
    private PersonRepository personRepository;
    @Autowired
    private PersonBasedataService personBasedataService;
    @Autowired
    private ApplicationService applicationService;
    @Autowired
    private ApplicationCommentService applicationCommentService;
    @Autowired
    private SickNoteService sickNoteService;
    @Autowired
    private SickNoteCommentService sickNoteCommentService;
    @Autowired
    private OvertimeService overtimeService;
    @Autowired
    private DepartmentService departmentService;
    @Autowired
    private VacationTypeService vacationTypeService;
    @Autowired
    private EntityManager entityManager;

    @Test
    void ensureUpdateKeepsCreatedAtOfPersistedPerson() {

        final Person person = personService.create("user", "Marlene", "Muster", "muster@example.org", List.of(), List.of(USER));
        final Long personId = person.getId();

        // detach from the persistence context, so that the following update behaves like a separate request would
        entityManager.flush();
        entityManager.clear();

        final Instant createdAt = personService.getPersonByID(personId).orElseThrow().getCreatedAt();

        personService.update(new PersonId(personId),
            PersonUpdate.ofPersonalData("user", "Marlene", "Muster", "new-mail@example.org"));

        entityManager.flush();
        entityManager.clear();

        final Person updatedPerson = personService.getPersonByID(personId).orElseThrow();
        assertThat(updatedPerson.getCreatedAt()).isEqualTo(createdAt);
        assertThat(updatedPerson.getEmail()).isEqualTo("new-mail@example.org");
    }

    @Test
    void ensureExternalPersonsAreNeitherActiveNorInactiveButExternal() {

        final Person employee = personService.create("employee", "Marlene", "Muster", "employee@example.org", List.of(NOTIFICATION_EMAIL_APPLICATION_ALLOWED), List.of(USER, OFFICE));
        final Person formerEmployee = personService.create("former", "Fritz", "Muster", "former@example.org", List.of(), List.of());
        final Person external = personService.create("external", "Erika", "Extern", "external@example.org", List.of(NOTIFICATION_EMAIL_APPLICATION_ALLOWED), List.of(USER, OFFICE));
        personService.update(external.getIdAsPersonId(), PersonUpdate.ofExternal(true));
        final Person formerExternal = personService.create("former-external", "Ernst", "Extern", "former-external@example.org", List.of(), List.of());
        personService.update(formerExternal.getIdAsPersonId(), PersonUpdate.ofExternal(true));

        final PersonPageRequest allPages = PersonPageRequest.of(0, 10);

        assertThat(personService.getActivePersons()).containsExactly(employee);
        assertThat(personService.getActivePersons(allPages, "").getContent()).containsExactly(employee);
        assertThat(personService.getActivePersonsByRole(OFFICE)).containsExactly(employee);
        assertThat(personService.getActivePersonsWithNotificationType(NOTIFICATION_EMAIL_APPLICATION_ALLOWED)).containsExactly(employee);
        assertThat(personService.numberOfActivePersons()).isOne();
        assertThat(personService.getInactivePersons()).containsExactly(formerEmployee);
        assertThat(personService.getInactivePersons(allPages, "").getContent()).containsExactly(formerEmployee);
        assertThat(personService.getExternalPersons(allPages, "").getContent()).containsExactlyInAnyOrder(external, formerExternal);
        assertThat(personService.getExternalPersons(allPages, "erika").getContent()).containsExactly(external);
    }

    @Test
    void ensurePersonLeavesAllDepartmentsWhenBecomingExternal() {

        final Person person = personService.create("person", "Marlene", "Muster", "muster@example.org", List.of(), List.of(USER));
        final Person colleague = personService.create("colleague", "Fritz", "Muster", "colleague@example.org", List.of(), List.of(USER));

        final Department department = new Department();
        department.setName("Buchhaltung");
        department.setMembers(List.of(person, colleague));
        department.setDepartmentHeads(List.of(person));
        department.setSecondStageAuthorities(List.of(person));
        final Department createdDepartment = departmentService.create(department);

        personService.update(person.getIdAsPersonId(), PersonUpdate.ofExternal(true));

        final Department updatedDepartment = departmentService.getDepartmentById(createdDepartment.getId()).orElseThrow();
        assertThat(updatedDepartment.getMembers()).containsExactly(colleague);
        assertThat(updatedDepartment.getDepartmentHeads()).isEmpty();
        assertThat(updatedDepartment.getSecondStageAuthorities()).isEmpty();
    }

    @Test
    void ensureNewPersonsAreInternal() {

        final Person person = personService.create("user", "Marlene", "Muster", "muster@example.org");

        assertThat(person.isExternal()).isFalse();
    }

    @Test
    void ensureUpdateWithImmutableCollectionsDirectlyAfterCreation() {

        final Person person = personService.create("user", "Marlene", "Muster", "muster@example.org", List.of(), List.of());

        // callers hand over immutable collections, e.g. Stream#toList, and the person is updated within the
        // very transaction it was created in, like the demo data creation does
        final Person updatedPerson = personService.update(person.getIdAsPersonId(),
            PersonUpdate.ofPermissions(List.of(USER))
                .withNotifications(List.of(MailNotification.NOTIFICATION_EMAIL_APPLICATION_ALLOWED)));

        assertThat(updatedPerson.getPermissions()).containsExactly(USER);
        assertThat(updatedPerson.getNotifications()).containsExactly(MailNotification.NOTIFICATION_EMAIL_APPLICATION_ALLOWED);
    }

    @Test
    void deletePerson() {

        final LocalDate now = LocalDate.now();
        final VacationType<?> vacationType = vacationTypeService.getActiveVacationTypes().getFirst();

        final Person personWithId = personService.create("user", "Marlene", "Muster", "muster@example.org", List.of(MailNotification.NOTIFICATION_EMAIL_APPLICATION_ALLOWED), List.of(USER));
        final Long personId = personWithId.getId();

        final PersonBasedata personBasedata = new PersonBasedata(new PersonId(personId), "42", "lala");
        personBasedataService.update(personBasedata);

        final Application application = new Application();
        application.setPerson(personWithId);
        application.setVacationType(vacationType);
        final Application applicationWithId = applicationService.save(application);

        final Application applicationWithCommentOfPerson = new Application();
        applicationWithCommentOfPerson.setVacationType(vacationType);
        final Application applicationWithCommentOfPersonWithId = applicationService.save(applicationWithCommentOfPerson);
        applicationCommentService.create(applicationWithCommentOfPersonWithId, ApplicationCommentAction.EDITED, Optional.of("Test"), personWithId);

        final Application applicationWithHolidayReplacementOfPerson = new Application();
        applicationWithHolidayReplacementOfPerson.setVacationType(vacationType);
        final HolidayReplacementEntity replacement = new HolidayReplacementEntity();
        replacement.setPerson(personWithId);
        applicationWithHolidayReplacementOfPerson.setHolidayReplacements(new ArrayList<>(List.of(replacement)));
        final Application applicationWithHolidayReplacementOfPersonWithId = applicationService.save(applicationWithHolidayReplacementOfPerson);

        final Application applicationWithCanceller = new Application();
        applicationWithCanceller.setCanceller(personWithId);
        applicationWithCanceller.setVacationType(vacationType);
        final Application applicationWithCancellerWithId = applicationService.save(applicationWithCanceller);

        final Application applicationWithBoss = new Application();
        applicationWithBoss.setBoss(personWithId);
        applicationWithBoss.setVacationType(vacationType);
        final Application applicationWithBossWithId = applicationService.save(applicationWithBoss);

        final Application applicationWithApplier = new Application();
        applicationWithApplier.setApplier(personWithId);
        applicationWithApplier.setVacationType(vacationType);
        final Application applicationWithApplierWithId = applicationService.save(applicationWithApplier);

        final SickNote sickNoteWithId =
            sickNoteService.save(SickNote.builder().person(personWithId).startDate(now.minusDays(5)).endDate(now.minusDays(3)).dayLength(DayLength.FULL).build());

        final SickNote sickNoteWithCommentWithId =
            sickNoteService.save(SickNote.builder().startDate(now.minusDays(1)).endDate(now.minusDays(1)).dayLength(DayLength.FULL).build());

        sickNoteCommentService.create(sickNoteWithCommentWithId, SickNoteCommentAction.COMMENTED, personWithId, "Test");

        final Overtime overtimeRecord = overtimeService.createOvertime(personWithId.getIdAsPersonId(), new DateRange(now, now), Duration.ZERO, personWithId.getIdAsPersonId(), "");

        final Department department = new Department();
        department.setName("department");
        department.setMembers(new ArrayList<>(List.of(personWithId)));
        department.setDepartmentHeads(new ArrayList<>(List.of(personWithId)));
        department.setSecondStageAuthorities(new ArrayList<>(List.of(personWithId)));
        final Department departmentWithId = departmentService.create(department);

        assertThat(personRepository.existsById(personId)).isTrue();
        assertThat(personRepository.findByUsernameIgnoreCase("user").get().getPermissions()).containsExactly(USER);
        assertThat(personBasedataService.getBasedataByPersonId(personId).get().personId().value()).isEqualTo(personId);
        assertThat(personRepository.findByPermissionsContainingAndNotificationsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(USER, MailNotification.NOTIFICATION_EMAIL_APPLICATION_ALLOWED)).hasSize(1);
        assertThat(personRepository.countByPermissionsContainingAndIdNotIn(USER, List.of(personId + 1))).isOne();
        assertThat(applicationService.getApplicationById(applicationWithId.getId())).hasValue(applicationWithId);
        assertThat(applicationCommentService.getCommentsByApplication(applicationWithCommentOfPersonWithId)).hasSize(1);
        assertThat(applicationService.getApplicationById(applicationWithHolidayReplacementOfPersonWithId.getId()).get().getHolidayReplacements()).hasSize(1);
        assertThat(applicationService.getApplicationById(applicationWithCancellerWithId.getId()).get().getCanceller()).isEqualTo(personWithId);
        assertThat(applicationService.getApplicationById(applicationWithBossWithId.getId()).get().getBoss()).isEqualTo(personWithId);
        assertThat(applicationService.getApplicationById(applicationWithApplierWithId.getId()).get().getApplier()).isEqualTo(personWithId);
        assertThat(sickNoteService.getById(sickNoteWithId.getId())).hasValue(sickNoteWithId);
        assertThat(sickNoteCommentService.getCommentsBySickNote(sickNoteWithCommentWithId)).hasSize(1);
        assertThat(overtimeService.getOvertimeById(overtimeRecord.id())).hasValue(overtimeRecord);
        assertThat(departmentService.getDepartmentById(departmentWithId.getId()).get().getMembers()).hasSize(1);
        assertThat(departmentService.getDepartmentById(departmentWithId.getId()).get().getDepartmentHeads()).hasSize(1);
        assertThat(departmentService.getDepartmentById(departmentWithId.getId()).get().getSecondStageAuthorities()).hasSize(1);

        personService.delete(personWithId.getIdAsPersonId(), new PersonId(personId + 1));

        assertThat(personRepository.existsById(personId)).isFalse();
        assertThat(personRepository.countByPermissionsContainingAndIdNotIn(USER, List.of(personId + 1))).isZero();
        assertThat(personRepository.findByPermissionsContainingAndNotificationsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(USER, MailNotification.NOTIFICATION_EMAIL_APPLICATION_ALLOWED)).isEmpty();
        assertThat(personBasedataService.getBasedataByPersonId(personId)).isEmpty();
        assertThat(applicationService.getApplicationById(applicationWithId.getId())).isEmpty();
        assertThat(applicationCommentService.getCommentsByApplication(applicationWithCommentOfPersonWithId).getFirst().person()).isNull();
        assertThat(applicationService.getApplicationById(applicationWithHolidayReplacementOfPersonWithId.getId()).get().getHolidayReplacements()).isEmpty();
        assertThat(applicationService.getApplicationById(applicationWithCancellerWithId.getId()).get().getCanceller()).isNull();
        assertThat(applicationService.getApplicationById(applicationWithBossWithId.getId()).get().getBoss()).isNull();
        assertThat(applicationService.getApplicationById(applicationWithApplierWithId.getId()).get().getApplier()).isNull();
        assertThat(sickNoteService.getById(sickNoteWithId.getId())).isEmpty();
        assertThat(sickNoteCommentService.getCommentsBySickNote(sickNoteWithCommentWithId).getFirst().getPerson()).isNull();
        assertThat(overtimeService.getOvertimeById(overtimeRecord.id())).isEmpty();
        assertThat(departmentService.getDepartmentById(departmentWithId.getId()).get().getMembers()).isEmpty();
        assertThat(departmentService.getDepartmentById(departmentWithId.getId()).get().getDepartmentHeads()).isEmpty();
        assertThat(departmentService.getDepartmentById(departmentWithId.getId()).get().getSecondStageAuthorities()).isEmpty();
    }
}
