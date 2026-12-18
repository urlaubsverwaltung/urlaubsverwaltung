package org.synyx.urlaubsverwaltung.person.extension;


import de.focus_shift.urlaubsverwaltung.extension.api.person.MailNotificationDTO;
import de.focus_shift.urlaubsverwaltung.extension.api.person.PersonDTO;
import de.focus_shift.urlaubsverwaltung.extension.api.person.RoleDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Sort;
import org.synyx.urlaubsverwaltung.person.MailNotification;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonPageRequest;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.PersonUpdate;
import org.synyx.urlaubsverwaltung.person.Role;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PersonServiceExtensionImplTest {

    @Mock
    private PersonService personService;

    @InjectMocks
    private PersonServiceExtensionImpl sut;

    private static Person anyPerson() {
        PersonDTO personDTO = anyPersonDTO(1L);
        final Person createdPerson = new Person(personDTO.username(), personDTO.lastName(), personDTO.firstName(), personDTO.email());
        createdPerson.setId(personDTO.id());
        createdPerson.setPermissions(Set.of(Role.USER));
        createdPerson.setNotifications(Set.of(MailNotification.NOTIFICATION_EMAIL_APPLICATION_ALLOWED));
        return createdPerson;
    }

    private static PersonDTO anyPersonDTO() {
        return anyPersonDTO(null);
    }

    private static PersonDTO anyPersonDTO(Long id) {
        return PersonDTO.builder()
            .id(id)
            .username("muster")
            .lastName("Muster")
            .firstName("Marlene")
            .email("muster@example.org")
            .enabled(true)
            .permissions(Set.of(RoleDTO.USER))
            .notifications(Set.of(MailNotificationDTO.NOTIFICATION_EMAIL_APPLICATION_ALLOWED))
            .build();
    }

    @Test
    void createHappyPath() {

        final Person createdPerson = new Person("muster", "Muster", "Marlene", "muster@example.org");
        createdPerson.setId(1L);
        createdPerson.setPermissions(List.of(Role.USER));
        createdPerson.setNotifications(List.of(MailNotification.NOTIFICATION_EMAIL_APPLICATION_ALLOWED));
        when(personService.create(any(String.class), any(String.class), any(String.class), any(String.class))).thenReturn(createdPerson);

        final PersonDTO createdDTO = sut.create(anyPersonDTO());
        assertThat(createdDTO.id()).isOne();
        assertThat(createdDTO.username()).isEqualTo("muster");
        assertThat(createdDTO.lastName()).isEqualTo("Muster");
        assertThat(createdDTO.firstName()).isEqualTo("Marlene");
        assertThat(createdDTO.email()).isEqualTo("muster@example.org");
        assertThat(createdDTO.permissions()).containsOnly(RoleDTO.USER);
        assertThat(createdDTO.notifications()).containsOnly(MailNotificationDTO.NOTIFICATION_EMAIL_APPLICATION_ALLOWED);
        assertThat(createdDTO.enabled()).isTrue();
    }

    @Test
    void updateHappyPath() {
        final PersonDTO personDTO = anyPersonDTO(1L);
        final Person createdPerson = anyPerson();

        when(personService.update(any(), any())).thenReturn(createdPerson);

        final PersonDTO updatedPersonDTO = sut.update(personDTO);

        assertThat(updatedPersonDTO).isNotNull();
        assertThat(updatedPersonDTO.id()).isOne();
        assertThat(updatedPersonDTO.username()).isEqualTo("muster");
        assertThat(updatedPersonDTO.lastName()).isEqualTo("Muster");
        assertThat(updatedPersonDTO.firstName()).isEqualTo("Marlene");
        assertThat(updatedPersonDTO.email()).isEqualTo("muster@example.org");
        assertThat(updatedPersonDTO.permissions()).containsOnly(RoleDTO.USER);
        assertThat(updatedPersonDTO.notifications()).containsOnly(MailNotificationDTO.NOTIFICATION_EMAIL_APPLICATION_ALLOWED);
        assertThat(updatedPersonDTO.enabled()).isTrue();


        verify(personService).update(new PersonId(1L), PersonUpdate
            .ofPersonalData("muster", "Marlene", "Muster", "muster@example.org")
            .withPermissions(Set.of(Role.USER))
            .withNotifications(Set.of(MailNotification.NOTIFICATION_EMAIL_APPLICATION_ALLOWED)));
    }

    @Test
    void updateKeepsPermissionsUnknownToExtensions() {

        final Person storedPerson = anyPerson();
        storedPerson.setPermissions(Set.of(Role.USER, Role.APPLICATION_REPORT_VIEW, Role.SICK_NOTE_REPORT_VIEW));
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(storedPerson));
        when(personService.update(any(), any())).thenReturn(storedPerson);

        final PersonDTO updatedPersonDTO = sut.update(anyPersonDTO(1L));

        verify(personService).update(new PersonId(1L), PersonUpdate
            .ofPersonalData("muster", "Marlene", "Muster", "muster@example.org")
            .withPermissions(Set.of(Role.USER, Role.APPLICATION_REPORT_VIEW, Role.SICK_NOTE_REPORT_VIEW))
            .withNotifications(Set.of(MailNotification.NOTIFICATION_EMAIL_APPLICATION_ALLOWED)));
        assertThat(updatedPersonDTO.permissions()).containsOnly(RoleDTO.USER);
    }

    @Test
    void updateDeactivatingPersonRemovesPermissionsUnknownToExtensions() {

        final Person storedPerson = anyPerson();
        storedPerson.setPermissions(Set.of(Role.USER, Role.APPLICATION_REPORT_VIEW, Role.SICK_NOTE_REPORT_VIEW));
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(storedPerson));
        when(personService.update(any(), any())).thenReturn(storedPerson);

        final PersonDTO deactivated = PersonDTO.builder()
            .id(1L)
            .username("muster")
            .lastName("Muster")
            .firstName("Marlene")
            .email("muster@example.org")
            .enabled(false)
            .permissions(Set.of(RoleDTO.USER))
            .notifications(Set.of(MailNotificationDTO.NOTIFICATION_EMAIL_APPLICATION_ALLOWED))
            .build();

        sut.update(deactivated);

        verify(personService).update(new PersonId(1L), PersonUpdate
            .ofPersonalData("muster", "Marlene", "Muster", "muster@example.org")
            .withPermissions(Set.of())
            .withNotifications(Set.of(MailNotification.NOTIFICATION_EMAIL_APPLICATION_ALLOWED)));
    }

    @Test
    void deleteHappyPath() {

        sut.delete(anyPersonDTO(1L), 42L);

        verify(personService).delete(new PersonId(1L), new PersonId(42L));
        verifyNoMoreInteractions(personService);
    }

    @Test
    void getPersonByIdHappyPath() {

        final PersonDTO personDTO = anyPersonDTO(1L);
        when(personService.getPersonByID(any())).thenReturn(Optional.of(anyPerson()));

        Optional<PersonDTO> personById = sut.getPersonById(personDTO.id());

        verify(personService).getPersonByID(personDTO.id());
        assertThat(personById).isPresent()
            .contains(personDTO);
    }

    @Test
    void ensureGetPersonByIdHandlesNotFound() {

        Optional<PersonDTO> personById = sut.getPersonById(1L);

        verify(personService).getPersonByID(1L);
        assertThat(personById).isEmpty();
    }

    @Test
    void getPersonByUsernameHappyPath() {

        final PersonDTO personDTO = anyPersonDTO(1L);
        when(personService.getPersonByUsername(any())).thenReturn(Optional.of(anyPerson()));

        Optional<PersonDTO> personById = sut.getPersonByUsername(personDTO.username());

        verify(personService).getPersonByUsername(personDTO.username());
        assertThat(personById).isPresent()
            .contains(personDTO);
    }

    @Test
    void ensureGetPersonByUsernameHandlesNotFound() {

        Optional<PersonDTO> personById = sut.getPersonByUsername("muster");

        verify(personService).getPersonByUsername("muster");
        assertThat(personById).isEmpty();
    }

    @Test
    void getPersonByMailAddressHappyPath() {

        final PersonDTO personDTO = anyPersonDTO(1L);
        when(personService.getPersonByMailAddress(any())).thenReturn(Optional.of(anyPerson()));

        Optional<PersonDTO> personById = sut.getPersonByMailAddress(personDTO.email());

        verify(personService).getPersonByMailAddress(personDTO.email());
        assertThat(personById).isPresent()
            .contains(personDTO);
    }

    @Test
    void ensureGetPersonByMailAddressHandlesNotFound() {

        Optional<PersonDTO> personById = sut.getPersonByUsername("muster");

        verify(personService).getPersonByUsername("muster");
        assertThat(personById).isEmpty();
    }

    @Test
    void getActivePersonsHappyPath() {

        PersonDTO anyPersonDTO = anyPersonDTO(1L);
        Person anyPerson = anyPerson();

        Page<Person> page = new PageImpl<>(List.of(anyPerson));
        when(personService.getActivePersons(any())).thenReturn(page);

        Stream<PersonDTO> result = sut.getActivePersons();

        ArgumentCaptor<PersonPageRequest> argumentCaptor = ArgumentCaptor.forClass(PersonPageRequest.class);
        verify(personService).getActivePersons(argumentCaptor.capture());

        PersonPageRequest pageableSearchQueryCaptor = argumentCaptor.getValue();
        assertThat(pageableSearchQueryCaptor).isNotNull();
        assertThat(pageableSearchQueryCaptor.getSort()).isEqualTo(Sort.unsorted());
        assertThat(pageableSearchQueryCaptor.getPageNumber()).isZero();
        assertThat(pageableSearchQueryCaptor.getPageSize()).isEqualTo(25);

        assertThat(result).containsOnly(anyPersonDTO);
    }

    @Test
    void ensureGetActivePersonsHandlesEmptyPage() {

        when(personService.getActivePersons(any())).thenReturn(Page.empty());

        Stream<PersonDTO> result = sut.getActivePersons();

        assertThat(result).isEmpty();
    }

    @Test
    void getInactivePersonsHappyPath() {

        PersonDTO anyPersonDTO = anyPersonDTO(1L);
        Person anyPerson = anyPerson();

        Page<Person> page = new PageImpl<>(List.of(anyPerson));
        when(personService.getInactivePersons(any())).thenReturn(page);

        Stream<PersonDTO> result = sut.getInactivePersons();

        ArgumentCaptor<PersonPageRequest> argumentCaptor = ArgumentCaptor.forClass(PersonPageRequest.class);
        verify(personService).getInactivePersons(argumentCaptor.capture());

        PersonPageRequest pageableSearchQueryCaptor = argumentCaptor.getValue();
        assertThat(pageableSearchQueryCaptor).isNotNull();
        assertThat(pageableSearchQueryCaptor.getSort()).isEqualTo(Sort.unsorted());
        assertThat(pageableSearchQueryCaptor.getPageNumber()).isZero();
        assertThat(pageableSearchQueryCaptor.getPageSize()).isEqualTo(25);

        assertThat(result).containsOnly(anyPersonDTO);
    }

    @Test
    void ensureGetInactivePersonsHandlesEmptyPage() {

        when(personService.getInactivePersons(any())).thenReturn(Page.empty());

        Stream<PersonDTO> result = sut.getInactivePersons();

        assertThat(result).isEmpty();
    }


    @Test
    void getSignedInUserHappyPath() {
        when(personService.getSignedInUser()).thenReturn(anyPerson());

        final PersonDTO signedInUser = sut.getSignedInUser();

        verify(personService).getSignedInUser();
        assertThat(signedInUser).isNotNull();
    }

    @Test
    void appointAsInitialUserIfNoInitialUserPresentHappyPath() {

        final PersonDTO personDTO = anyPersonDTO(1L);
        final Person person = anyPerson();
        when(personService.appointAsOfficeUserIfNoOfficeUserPresent(new PersonId(1L))).thenReturn(person);

        final PersonDTO appointedPerson = sut.appointAsInitialUserIfNoInitialUserPresent(personDTO);

        assertThat(appointedPerson).isNotNull();
        assertThat(appointedPerson.id()).isOne();
        assertThat(appointedPerson.username()).isEqualTo("muster");
        assertThat(appointedPerson.lastName()).isEqualTo("Muster");
        assertThat(appointedPerson.firstName()).isEqualTo("Marlene");
        assertThat(appointedPerson.email()).isEqualTo("muster@example.org");
        assertThat(appointedPerson.permissions()).containsOnly(RoleDTO.USER);
        assertThat(appointedPerson.notifications()).containsOnly(MailNotificationDTO.NOTIFICATION_EMAIL_APPLICATION_ALLOWED);
        assertThat(appointedPerson.enabled()).isTrue();

        verify(personService).appointAsOfficeUserIfNoOfficeUserPresent(new PersonId(1L));
    }
}
