package org.synyx.urlaubsverwaltung.person;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.synyx.urlaubsverwaltung.account.AccountInteractionService;
import org.synyx.urlaubsverwaltung.workingtime.WorkingTimeWriteService;

import java.time.Clock;
import java.time.Instant;
import java.time.Year;
import java.util.List;
import java.util.Optional;

import static java.time.ZoneOffset.UTC;
import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.TestDataCreator.createPerson;
import static org.synyx.urlaubsverwaltung.person.MailNotification.NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED;
import static org.synyx.urlaubsverwaltung.person.MailNotification.NOTIFICATION_EMAIL_REMAINING_VACATION_DAYS_CARRIED_OVER_MANAGEMENT_ALL;
import static org.synyx.urlaubsverwaltung.person.MailNotification.NOTIFICATION_EMAIL_REMAINING_VACATION_DAYS_EXPIRED_MANAGEMENT_ALL;
import static org.synyx.urlaubsverwaltung.person.MailNotification.NOTIFICATION_EMAIL_SICK_NOTE_CANCELLED_BY_MANAGEMENT_TO_MANAGEMENT;
import static org.synyx.urlaubsverwaltung.person.Role.BOSS;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

@ExtendWith(MockitoExtension.class)
class PersonServiceImplTest {

    private PersonServiceImpl sut;

    @Mock
    private PersonRepository personRepository;
    @Mock
    private AccountInteractionService accountInteractionService;
    @Mock
    private WorkingTimeWriteService workingTimeWriteService;
    @Mock
    private SecurityContext securityContext;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Captor
    private ArgumentCaptor<PersonCreatedEvent> personCreatedEventArgumentCaptor;
    @Captor
    private ArgumentCaptor<PersonDeletedEvent> personDeletedEventArgumentCaptor;
    @Captor
    private ArgumentCaptor<PersonPermissionsChangedEvent> personPermissionsChangedEventArgumentCaptor;
    @Captor
    private ArgumentCaptor<PersonExternalChangedEvent> personExternalChangedEventArgumentCaptor;

    private final Clock clock = Clock.fixed(Instant.now(), UTC);

    @BeforeEach
    void setUp() {
        sut = new PersonServiceImpl(personRepository, accountInteractionService, workingTimeWriteService, applicationEventPublisher, clock);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void ensureDefaultAccountAndWorkingTimeCreation() {
        when(personRepository.save(any(Person.class))).thenReturn(new Person());

        sut.create("rick", "Rick", "Grimes", "rick@grimes.de", emptyList(), emptyList());
        verify(accountInteractionService).createDefaultAccount(any(Person.class));
        verify(workingTimeWriteService).createDefaultWorkingTime(any(Person.class));
    }

    @Test
    void ensurePersonCreatedEventIsFired() {

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());
        final Person person = sut.create("rick", "Rick", "Grimes", "rick@grimes.de");

        verify(applicationEventPublisher).publishEvent(personCreatedEventArgumentCaptor.capture());
        assertThat(personCreatedEventArgumentCaptor.getValue().getUsername()).isEqualTo(person.getUsername());
    }

    @Test
    void ensureCreatedPersonHasStrippedUsername() {

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person createdPerson = sut.create("  rick ", "", "", "r", List.of(), List.of());
        assertThat(createdPerson.getUsername()).isEqualTo("rick");
    }

    @Test
    void ensureDefaultNotificationsDoNotContainSickNoteCancelledToManagement() {

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person createdPerson = sut.create("rick", "Rick", "Grimes", "rick@grimes.de");
        assertThat(createdPerson.getNotifications()).doesNotContain(NOTIFICATION_EMAIL_SICK_NOTE_CANCELLED_BY_MANAGEMENT_TO_MANAGEMENT);
    }

    @Test
    void ensureCreatedPersonHasStrippedFirstName() {

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person createdPerson = sut.create("", " Rick  ", "", "r", List.of(), List.of());
        assertThat(createdPerson.getFirstName()).isEqualTo("Rick");
    }

    @Test
    void ensureCreatedPersonHasStrippedLastName() {

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person createdPerson = sut.create("", "", " Grimes  ", "r", List.of(), List.of());
        assertThat(createdPerson.getLastName()).isEqualTo("Grimes");
    }

    @Test
    void ensureCreatedPersonHasStrippedEmail() {

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person createdPerson = sut.create("", "", "", " rick@grimes.de  ", List.of(), List.of());
        assertThat(createdPerson.getEmail()).isEqualTo("rick@grimes.de");
    }

    @Test
    void ensureCreatedPersonHasCorrectAttributes() {

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person createdPerson = sut.create("rick", "Rick", "Grimes", "rick@grimes.de", List.of(NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED), List.of(USER, BOSS));
        assertThat(createdPerson.getUsername()).isEqualTo("rick");
        assertThat(createdPerson.getFirstName()).isEqualTo("Rick");
        assertThat(createdPerson.getLastName()).isEqualTo("Grimes");
        assertThat(createdPerson.getEmail()).isEqualTo("rick@grimes.de");

        assertThat(createdPerson.getNotifications())
            .hasSize(1)
            .contains(NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED);

        assertThat(createdPerson.getPermissions())
            .hasSize(2)
            .contains(USER, BOSS);

        verify(accountInteractionService).createDefaultAccount(any());
        verify(workingTimeWriteService).createDefaultWorkingTime(any());
    }

    @Test
    void ensureCreatesPersonWithoutEmail() {

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        // the oidc login passes null when the email claim is missing or invalid
        final Person createdPerson = sut.create("rick", "Rick", "Grimes", null, null);
        assertThat(createdPerson.getUsername()).isEqualTo("rick");
        assertThat(createdPerson.getEmail()).isNull();
    }

    @Test
    void ensureCreatedPersonIsPersisted() {

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person savedPerson = sut.create("muster", "Marlene", "Muster", "muster@example.org");
        assertThat(savedPerson.getUsername()).isEqualTo("muster");
        assertThat(savedPerson.getLastName()).isEqualTo("Muster");
        assertThat(savedPerson.getFirstName()).isEqualTo("Marlene");
        assertThat(savedPerson.getEmail()).isEqualTo("muster@example.org");
    }

    @Test
    void ensureNotificationIsSendForCreatedPerson() {

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person createdPerson = sut.create("muster", "Marlene", "Muster", "muster@example.org");

        verify(applicationEventPublisher).publishEvent(personCreatedEventArgumentCaptor.capture());

        final PersonCreatedEvent personCreatedEvent = personCreatedEventArgumentCaptor.getValue();
        assertThat(personCreatedEvent.getSource()).isEqualTo(sut);
        assertThat(personCreatedEvent.getPersonId()).isEqualTo(createdPerson.getId());
        assertThat(personCreatedEvent.getPersonNiceName()).isEqualTo(createdPerson.getNiceName());
    }

    @Test
    void ensureCreatedPersonHasCreatedAtSetToNow() {

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person createdPerson = sut.create("rick", "Rick", "Grimes", "rick@grimes.de");
        assertThat(createdPerson.getCreatedAt()).isEqualTo(Instant.now(clock));
    }

    @Test
    void ensureUpdatedPersonIsPersisted() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        when(personRepository.findById(1L)).thenReturn(Optional.of(person));
        when(personRepository.save(person)).thenReturn(person);

        sut.update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER)));
        verify(personRepository).save(person);
    }

    @Test
    void ensureUpdatedPersonKeepsCreatedAtOfExistingPerson() {

        final Instant originalCreatedAt = Instant.now(clock).minusSeconds(60 * 60 * 24 * 365);

        final Person existingPerson = new Person("muster", "Muster", "Marlene", "muster@example.org");
        existingPerson.setId(1L);
        existingPerson.setCreatedAt(originalCreatedAt);
        when(personRepository.findById(1L)).thenReturn(Optional.of(existingPerson));

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person updatedPerson = sut.update(new PersonId(1L),
            PersonUpdate.ofPersonalData("muster", "Marlene", "Muster", "new-mail@example.org"));

        assertThat(updatedPerson.getCreatedAt()).isEqualTo(originalCreatedAt);
        assertThat(updatedPerson.getEmail()).isEqualTo("new-mail@example.org");
    }

    @Test
    void ensureCreatedPersonHasGivenEmailVerified() {

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person createdPerson = sut.create("rick", "Rick", "Grimes", "rick@grimes.de", false);
        assertThat(createdPerson.getEmailVerified()).isFalse();
    }

    @Test
    void ensureCreatedPersonHasUnknownEmailVerifiedIfNotGiven() {

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person createdPerson = sut.create("rick", "Rick", "Grimes", "rick@grimes.de");
        assertThat(createdPerson.getEmailVerified()).isNull();
    }

    @Test
    void ensureUpdateSetsEmailVerified() {

        final Person existingPerson = new Person("muster", "Muster", "Marlene", "muster@example.org");
        existingPerson.setId(1L);
        when(personRepository.findById(1L)).thenReturn(Optional.of(existingPerson));
        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person updatedPerson = sut.update(new PersonId(1L),
            PersonUpdate.ofPersonalData("muster", "Marlene", "Muster", "muster@example.org").withEmailVerified(true));

        assertThat(updatedPerson.getEmailVerified()).isTrue();
    }

    @Test
    void ensureUpdateSetsEmailVerifiedToUnknown() {

        final Person existingPerson = new Person("muster", "Muster", "Marlene", "muster@example.org");
        existingPerson.setId(1L);
        existingPerson.setEmailVerified(false);
        when(personRepository.findById(1L)).thenReturn(Optional.of(existingPerson));
        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person updatedPerson = sut.update(new PersonId(1L),
            PersonUpdate.ofPersonalData("muster", "Marlene", "Muster", "muster@example.org").withEmailVerified(null));

        assertThat(updatedPerson.getEmailVerified()).isNull();
    }

    @Test
    void ensureUpdateKeepsEmailVerifiedIfNotGivenAndEmailIsUnchanged() {

        final Person existingPerson = new Person("muster", "Muster", "Marlene", "muster@example.org");
        existingPerson.setId(1L);
        existingPerson.setEmailVerified(false);
        when(personRepository.findById(1L)).thenReturn(Optional.of(existingPerson));
        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person updatedPerson = sut.update(new PersonId(1L),
            PersonUpdate.ofPersonalData("muster", "Marlene", "Muster", "muster@example.org"));

        assertThat(updatedPerson.getEmailVerified()).isFalse();
    }

    @Test
    void ensureUpdateResetsEmailVerifiedToUnknownIfEmailChangesWithoutEmailVerified() {

        final Person existingPerson = new Person("muster", "Muster", "Marlene", "muster@example.org");
        existingPerson.setId(1L);
        existingPerson.setEmailVerified(true);
        when(personRepository.findById(1L)).thenReturn(Optional.of(existingPerson));
        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person updatedPerson = sut.update(new PersonId(1L),
            PersonUpdate.ofPersonalData("muster", "Marlene", "Muster", "new-mail@example.org"));

        assertThat(updatedPerson.getEmailVerified()).isNull();
    }

    @Test
    void ensureThrowsIfPersonToBeUpdatedDoesNotExist() {

        when(personRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatIllegalArgumentException()
            .isThrownBy(() -> sut.update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER))));
    }

    @Test
    void ensureSaveCallsCorrectDaoMethod() {

        when(personRepository.save(any())).thenAnswer(returnsFirstArg());

        final Person savedPerson = sut.create("muster", "Marlene", "Muster", "muster@example.org");
        assertThat(savedPerson.getUsername()).isEqualTo("muster");
        assertThat(savedPerson.getLastName()).isEqualTo("Muster");
        assertThat(savedPerson.getFirstName()).isEqualTo("Marlene");
        assertThat(savedPerson.getEmail()).isEqualTo("muster@example.org");
    }

    @Test
    void ensureGetPersonByIDCallsCorrectDaoMethod() {

        sut.getPersonByID(123L);
        verify(personRepository).findById(123L);
    }

    @Test
    void ensureGetPersonByLoginCallsCorrectDaoMethod() {
        final String username = "foo";
        sut.getPersonByUsername(username);

        verify(personRepository).findByUsernameIgnoreCase(username);
    }

    @Test
    void ensureGetPersonByMailAddressDelegatesToRepository() {
        final String mailAddress = "foo@bar.test";
        sut.getPersonByMailAddress(mailAddress);

        verify(personRepository).findByEmailIgnoreCase(mailAddress);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void ensureGetPersonByMailAddressReturnsEmptyWithoutMailAddress(String mailAddress) {

        final Optional<Person> actual = sut.getPersonByMailAddress(mailAddress);

        assertThat(actual).isEmpty();
        verifyNoInteractions(personRepository);
    }

    @Test
    void ensureGetAllPersonsHavingAccountInYear() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);

        final Instant yearStart = Instant.parse("2025-01-01T00:00:00Z");
        final Instant yearEnd = Instant.parse("2026-01-01T00:00:00Z");
        when(personRepository.findAllWithAccountByYear(2025, yearStart, yearEnd)).thenReturn(List.of(person));

        final List<Person> actual = sut.getAllPersonsHavingAccountInYear(Year.of(2025));
        assertThat(actual).containsExactly(person);
    }

    @Test
    void ensureGetActivePersonsReturnsOnlyPersonsThatHaveUserRole() {

        final Person user = new Person("muster", "Muster", "Marlene", "muster@example.org");
        user.setPermissions(List.of(USER));

        final Person boss = new Person("muster", "Muster", "Marlene", "muster@example.org");
        boss.setPermissions(asList(USER, BOSS));

        final Person office = new Person("muster", "Muster", "Marlene", "muster@example.org");
        office.setPermissions(asList(USER, BOSS, OFFICE));

        when(personRepository.findByPermissionsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(USER)).thenReturn(List.of(user, boss, office));

        final List<Person> activePersons = sut.getActivePersons();
        assertThat(activePersons)
            .hasSize(3)
            .contains(user)
            .contains(boss)
            .contains(office);
    }

    @Test
    void ensureGetActivePersonsPage() {

        final Page<Person> expected = Page.empty();

        final PageRequest repoPageRequest = PageRequest.of(1, 100);
        when(personRepository.findByPermissionsContainingAndNiceNameContainingIgnoreCase(USER, "name-query", repoPageRequest))
            .thenReturn(expected);

        final PersonPageRequest personPageRequest = PersonPageRequest.of(1, 100, Sort.unsorted());

        final Page<Person> actual = sut.getActivePersons(personPageRequest, "name-query");
        assertThat(actual).isSameAs(expected);
    }

    @Test
    void ensureGetInactivePersonsReturnsOnlyPersonsThatHaveNoUserRole() {

        final Person user = new Person("muster", "Muster", "Marlene", "muster@example.org");
        user.setPermissions(List.of());

        when(personRepository.findByPermissionsNotContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(USER)).thenReturn(List.of(user));

        final List<Person> activePersons = sut.getInactivePersons();
        assertThat(activePersons)
            .containsExactly(user);
    }

    @Test
    void ensureGetInactivePersonsPage() {

        final Page<Person> expected = Page.empty();

        // currently a hard coded pageRequest is used in implementation
        final PageRequest pageRequestInternal = PageRequest.of(1, 100, Sort.Direction.ASC, "firstName", "lastName");
        when(personRepository.findByPermissionsNotContainingAndByNiceNameContainingIgnoreCase(USER, "name-query", pageRequestInternal)).thenReturn(expected);

        final PersonPageRequest personPageRequest = PersonPageRequest.of(1, 100, Sort.by("firstName"));

        final Page<Person> actual = sut.getInactivePersons(personPageRequest, "name-query");
        assertThat(actual).isSameAs(expected);
    }

    @Test
    void ensureGetPersonsByRoleReturnsOnlyPersonsWithTheGivenRole() {

        final Person boss = new Person("muster", "Muster", "Marlene", "muster@example.org");
        boss.setPermissions(asList(USER, BOSS));

        final Person bossOffice = new Person("muster", "Muster", "Marlene", "muster@example.org");
        bossOffice.setPermissions(asList(USER, BOSS, OFFICE));

        when(personRepository.findByPermissionsContainingAndPermissionsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(BOSS, USER)).thenReturn(asList(boss, bossOffice));

        final List<Person> filteredList = sut.getActivePersonsByRole(BOSS);
        assertThat(filteredList)
            .hasSize(2)
            .contains(boss)
            .contains(bossOffice);
    }

    @Test
    void ensureGetPersonsByNotificationTypeReturnsOnlyPersonsWithTheGivenNotificationType() {

        final Person boss = new Person("muster", "Muster", "Marlene", "muster@example.org");
        boss.setPermissions(asList(USER, BOSS));
        boss.setNotifications(List.of(NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED));

        final Person office = new Person("muster", "Muster", "Marlene", "muster@example.org");
        office.setPermissions(asList(USER, BOSS, OFFICE));
        office.setNotifications(asList(NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED, NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED));

        when(personRepository.findByPermissionsContainingAndNotificationsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(USER, NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED)).thenReturn(List.of(boss, office));

        final List<Person> filteredList = sut.getActivePersonsWithNotificationType(NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED);
        assertThat(filteredList)
            .hasSize(2)
            .contains(boss)
            .contains(office);
    }

    @Test
    void ensureThrowsIfNoPersonCanBeFoundForTheCurrentlySignedInUser() {
        assertThatIllegalStateException()
            .isThrownBy(() -> sut.getSignedInUser());
    }

    @Test
    void ensureReturnsPersonForCurrentlySignedInUser() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        when(personRepository.findByUsernameIgnoreCase("muster")).thenReturn(Optional.of(person));

        final Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn(person.getUsername());
        when(securityContext.getAuthentication()).thenReturn(authentication);
        SecurityContextHolder.setContext(securityContext);

        final Person signedInUser = sut.getSignedInUser();
        assertThat(signedInUser).isEqualTo(person);
    }

    @Test
    void ensureThrowsIllegalOnNullAuthentication() {
        assertThatIllegalStateException()
            .isThrownBy(() -> sut.getSignedInUser());
    }

    @Test
    void ensureCanAppointPersonAsOfficeUser() {

        when(personRepository.findByPermissionsContainingAndPermissionsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(OFFICE, USER)).thenReturn(emptyList());
        when(personRepository.save(any())).then(returnsFirstArg());

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER));
        when(personRepository.findById(1L)).thenReturn(Optional.of(person));
        assertThat(person.getPermissions()).containsOnly(USER);

        final Person personWithOfficeRole = sut.appointAsOfficeUserIfNoOfficeUserPresent(new PersonId(1L));
        assertThat(personWithOfficeRole.getPermissions())
            .hasSize(2)
            .contains(USER, OFFICE);
    }

    @Test
    void ensureAppointPersonAsOfficeUserPublishesPermissionsChangedEvent() {

        when(personRepository.findByPermissionsContainingAndPermissionsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(OFFICE, USER)).thenReturn(emptyList());
        when(personRepository.save(any())).then(returnsFirstArg());

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER));
        when(personRepository.findById(1L)).thenReturn(Optional.of(person));

        sut.appointAsOfficeUserIfNoOfficeUserPresent(new PersonId(1L));

        verify(applicationEventPublisher).publishEvent(personPermissionsChangedEventArgumentCaptor.capture());
        final PersonPermissionsChangedEvent event = personPermissionsChangedEventArgumentCaptor.getValue();
        assertThat(event.personId()).isEqualTo(1L);
        assertThat(event.previousPermissions()).containsExactly(USER);
        assertThat(event.currentPermissions()).containsExactlyInAnyOrder(USER, OFFICE);
        assertThat(event.grantedPermissions()).containsExactly(OFFICE);
        assertThat(event.revokedPermissions()).isEmpty();
    }

    @Test
    void ensureCanNotAppointPersonAsOfficeUser() {

        final Person officePerson = new Person();
        officePerson.setPermissions(List.of(OFFICE));
        when(personRepository.findByPermissionsContainingAndPermissionsContainingAndExternalFalseOrderByFirstNameAscLastNameAsc(OFFICE, USER)).thenReturn(List.of(officePerson));

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER));
        when(personRepository.findById(1L)).thenReturn(Optional.of(person));
        assertThat(person.getPermissions()).containsOnly(USER);

        final Person personWithOfficeRole = sut.appointAsOfficeUserIfNoOfficeUserPresent(new PersonId(1L));
        assertThat(personWithOfficeRole.getPermissions())
            .containsOnly(USER);

        verify(personRepository, never()).save(any());
    }

    @Test
    void ensureAppointPersonAsOfficeUserThrowsForUnknownPerson() {

        when(personRepository.findById(1L)).thenReturn(Optional.empty());

        final PersonId personId = new PersonId(1L);
        assertThatIllegalArgumentException()
            .isThrownBy(() -> sut.appointAsOfficeUserIfNoOfficeUserPresent(personId))
            .withMessage("Can not find a person for ID = 1");
    }

    @Test
    void ensurePersonUpdatedEventIsFiredAfterUpdate() {

        final Person activePerson = createPerson("active person", USER);
        activePerson.setId(1L);
        when(personRepository.findById(1L)).thenReturn(Optional.of(activePerson));
        when(personRepository.save(activePerson)).thenReturn(activePerson);

        sut.update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER)));
        verify(applicationEventPublisher).publishEvent(any(PersonUpdatedEvent.class));
    }

    @Test
    void ensurePersonDisabledEventIsFiredAfterPersonUpdate() {

        final Person activePerson = createPerson("active person", USER);
        activePerson.setId(1L);
        when(personRepository.findById(1L)).thenReturn(Optional.of(activePerson));
        when(personRepository.save(activePerson)).thenReturn(activePerson);

        sut.update(new PersonId(1L), PersonUpdate.ofPermissions(List.of()));
        verify(applicationEventPublisher).publishEvent(any(PersonDisabledEvent.class));
    }

    @Test
    void ensurePersonDisabledEventIsNotFiredAfterUpdateOfAlreadyInactivePerson() {

        final Person inactivePerson = createPerson("inactive person");
        inactivePerson.setId(1L);
        when(personRepository.findById(1L)).thenReturn(Optional.of(inactivePerson));
        when(personRepository.save(inactivePerson)).thenReturn(inactivePerson);

        sut.update(new PersonId(1L), PersonUpdate.ofPersonalData("inactive person", "Marlene", "Muster", "muster@example.org"));
        verify(applicationEventPublisher, never()).publishEvent(any(PersonDisabledEvent.class));
    }

    @Test
    void ensurePersonExternalChangedEventIsFiredWhenPersonBecomesExternal() {

        final Person person = createPerson("person", USER);
        person.setId(1L);
        when(personRepository.findById(1L)).thenReturn(Optional.of(person));
        when(personRepository.save(person)).thenReturn(person);

        sut.update(new PersonId(1L), PersonUpdate.ofExternal(true));

        verify(applicationEventPublisher).publishEvent(personExternalChangedEventArgumentCaptor.capture());
        assertThat(personExternalChangedEventArgumentCaptor.getValue())
            .isEqualTo(new PersonExternalChangedEvent(1L, true, Instant.now(clock)));
    }

    @Test
    void ensurePersonExternalChangedEventIsNotFiredWhenExternalStaysTheSame() {

        final Person person = createPerson("person", USER);
        person.setId(1L);
        person.setExternal(true);
        when(personRepository.findById(1L)).thenReturn(Optional.of(person));
        when(personRepository.save(person)).thenReturn(person);

        sut.update(new PersonId(1L), PersonUpdate.ofExternal(true));

        verify(applicationEventPublisher, never()).publishEvent(any(PersonExternalChangedEvent.class));
    }

    @Test
    void ensurePersonDisabledEventIsNotFiredAfterPersonUpdateAndRoleUser() {

        final Person inactivePerson = createPerson("inactive person", USER);
        inactivePerson.setId(1L);
        when(personRepository.findById(1L)).thenReturn(Optional.of(inactivePerson));
        when(personRepository.save(inactivePerson)).thenReturn(inactivePerson);

        sut.update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER)));
        verify(applicationEventPublisher, never()).publishEvent(any(PersonDisabledEvent.class));
    }

    @Test
    void ensurePersonPermissionsChangedEventIsFiredWhenPermissionsChange() {

        final Person previousPerson = createPerson("muster", USER, BOSS);
        previousPerson.setId(1L);
        when(personRepository.findById(1L)).thenReturn(Optional.of(previousPerson));

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        sut.update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER, OFFICE)));

        verify(applicationEventPublisher).publishEvent(personPermissionsChangedEventArgumentCaptor.capture());
        final PersonPermissionsChangedEvent event = personPermissionsChangedEventArgumentCaptor.getValue();
        assertThat(event.personId()).isEqualTo(1L);
        assertThat(event.previousPermissions()).containsExactlyInAnyOrder(USER, BOSS);
        assertThat(event.currentPermissions()).containsExactlyInAnyOrder(USER, OFFICE);
        assertThat(event.grantedPermissions()).containsExactly(OFFICE);
        assertThat(event.revokedPermissions()).containsExactly(BOSS);
    }

    @Test
    void ensurePersonPermissionsChangedEventIsNotFiredWhenPermissionsDoNotChange() {

        final Person previousPerson = createPerson("muster", USER, BOSS);
        previousPerson.setId(1L);
        when(personRepository.findById(1L)).thenReturn(Optional.of(previousPerson));

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        sut.update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER, BOSS)));

        verify(applicationEventPublisher, never()).publishEvent(any(PersonPermissionsChangedEvent.class));
    }

    @Test
    void numberOfActivePersons() {

        when(personRepository.countByPermissionsContainingAndExternalFalse(USER)).thenReturn(2);

        final int numberOfActivePersons = sut.numberOfActivePersons();
        assertThat(numberOfActivePersons).isEqualTo(2);
    }

    @Test
    void deletesExistingPersonDelegatesAndSendsEvent() {

        final Person person = new Person();
        final long personId = 42;
        person.setId(personId);
        when(personRepository.findById(personId)).thenReturn(Optional.of(person));

        sut.delete(new PersonId(personId), new PersonId(1L));

        final InOrder inOrder = inOrder(applicationEventPublisher, accountInteractionService, workingTimeWriteService, personRepository);

        inOrder.verify(personRepository).findById(42L);
        inOrder.verify(applicationEventPublisher).publishEvent(personDeletedEventArgumentCaptor.capture());
        assertThat(personDeletedEventArgumentCaptor.getValue().person())
            .isEqualTo(person);

        inOrder.verify(accountInteractionService).deleteAllByPerson(person);
        inOrder.verify(workingTimeWriteService).deleteAllByPerson(person);
        inOrder.verify(personRepository).delete(person);
    }

    @Test
    void deletingNotExistingPersonThrowsException() {

        when(personRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> sut.delete(new PersonId(1L), new PersonId(2L))).isInstanceOf(IllegalArgumentException.class);

        verify(personRepository).findById(1L);
        verifyNoMoreInteractions(applicationEventPublisher, workingTimeWriteService, accountInteractionService, personRepository);
    }

    @Test
    void numberOfPersonsWithRoleWithoutId() {

        when(personRepository.countByPermissionsContainingAndIdNotIn(OFFICE, List.of(1L))).thenReturn(2);

        final int numberOfOfficeExceptId = sut.numberOfPersonsWithOfficeRoleExcludingPerson(1);
        assertThat(numberOfOfficeExceptId).isEqualTo(2);
    }

    @Test
    void ensureCreatedPersonDoesNotGetTheRemainingVacationDaysNotifications() {

        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person createdPerson = sut.create("muster", "Marlene", "Muster", "muster@example.org");

        // the notifications are for office only and have to be activated manually
        assertThat(createdPerson.getNotifications()).isNotEmpty()
            .doesNotContain(NOTIFICATION_EMAIL_REMAINING_VACATION_DAYS_CARRIED_OVER_MANAGEMENT_ALL, NOTIFICATION_EMAIL_REMAINING_VACATION_DAYS_EXPIRED_MANAGEMENT_ALL);
    }

    @Test
    void ensureRemainingVacationDaysNotificationsAreNotEnabledWhenPersonBecomesOffice() {

        final Person person = new Person("muster", "Muster", "Marlene", "muster@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER));
        person.setNotifications(List.of(NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED));
        when(personRepository.findById(1L)).thenReturn(Optional.of(person));
        when(personRepository.save(any(Person.class))).thenAnswer(returnsFirstArg());

        final Person updatedPerson = sut.update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER, OFFICE)));

        // office has to activate the notifications manually
        assertThat(updatedPerson.getNotifications()).containsExactly(NOTIFICATION_EMAIL_APPLICATION_MANAGEMENT_APPLIED);
    }
}
