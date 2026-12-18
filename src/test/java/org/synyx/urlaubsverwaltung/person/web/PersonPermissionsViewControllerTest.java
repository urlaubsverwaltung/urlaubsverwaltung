package org.synyx.urlaubsverwaltung.person.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.validation.Errors;
import org.synyx.urlaubsverwaltung.department.Department;
import org.synyx.urlaubsverwaltung.department.DepartmentService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonMailService;
import org.synyx.urlaubsverwaltung.person.PersonId;
import org.synyx.urlaubsverwaltung.person.PersonProperties;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.PersonUpdate;
import org.synyx.urlaubsverwaltung.person.Role;
import org.synyx.urlaubsverwaltung.person.UnknownPersonException;
import org.synyx.urlaubsverwaltung.search.SearchContext;
import org.synyx.urlaubsverwaltung.search.PersonSearchUiFragmentSupplier;
import org.synyx.urlaubsverwaltung.search.PersonSuggestionUrlStrategy;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasProperty;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.USER;
import static org.synyx.urlaubsverwaltung.person.web.PersonPermissionsRoleDto.DEPARTMENT_HEAD;
import static org.synyx.urlaubsverwaltung.person.web.PersonPermissionsRoleDto.SECOND_STAGE_AUTHORITY;

@ExtendWith(MockitoExtension.class)
class PersonPermissionsViewControllerTest {

    private PersonPermissionsViewController sut;

    @Mock
    private PersonService personService;
    @Mock
    private DepartmentService departmentService;
    @Mock
    private PersonMailService personMailService;
    @Mock
    private PersonPermissionsDtoValidator validator;
    @Mock
    private PersonSearchUiFragmentSupplier personSearchUiFragmentSupplier;

    private PersonProperties personProperties;

    @BeforeEach
    void setUp() {
        personProperties = new PersonProperties();
        sut = new PersonPermissionsViewController(personService, departmentService, personMailService, validator,
            personSearchUiFragmentSupplier, personProperties);
    }

    @Nested
    class PersonSearch {

        @Test
        void personSearchUiFragmentSupplier() {
            assertThat(sut.personSearchUiFragmentSupplier()).isSameAs(personSearchUiFragmentSupplier);
        }

        @Test
        void linksToPermissionsOfPerson() {

            final Person suggestion = new Person();
            suggestion.setId(42L);

            final PersonSuggestionUrlStrategy strategy = sut.personSuggestionUrlStrategy();

            final String actual = strategy.buildSuggestionMainLink(suggestion, searchContext());
            assertThat(actual).isEqualTo("/web/person/42/permissions");
        }
    }

    @Test
    void showPersonPermissionsFormUsesPersonsWithGivenId() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));

        perform(get("/web/person/1/permissions"))
            .andExpect(model().attribute("person", hasProperty("id", is(1L))));
    }

    @Test
    void showPersonPermissionsMarksPersonWithoutUserRoleAsInactive() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of());
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));

        perform(get("/web/person/1/permissions"))
            .andExpect(model().attribute("person", hasProperty("permissions", contains(PersonPermissionsRoleDto.INACTIVE))))
            .andExpect(model().attribute("person", hasProperty("isInactive", is(true))));
    }

    @Test
    void showPersonPermissionsDoesNotMarkPersonWithUserRoleAsInactive() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of(USER, OFFICE));
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));

        perform(get("/web/person/1/permissions"))
            .andExpect(model().attribute("person", hasProperty("permissions", contains(PersonPermissionsRoleDto.USER, PersonPermissionsRoleDto.OFFICE))))
            .andExpect(model().attribute("person", hasProperty("isInactive", is(false))));
    }

    @Test
    void showPersonPermissionsMarksExternalPerson() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of(USER, Role.APPLICATION_REPORT_VIEW, Role.SICK_NOTE_REPORT_VIEW));
        person.setExternal(true);
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));

        perform(get("/web/person/1/permissions"))
            .andExpect(model().attribute("person", hasProperty("external", is(true))));
    }

    @Test
    void showPersonPermissionsForUnknownIdThrowsUnknownPersonException() {
        assertThatThrownBy(() ->
            perform(get("/web/person/675/permissions"))
        ).hasCauseInstanceOf(UnknownPersonException.class);
    }

    @Test
    void showPersonPermissionsAddsDepartmentsToModel() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));

        final List<Department> departments = List.of(new Department());
        final List<Department> departmentHeadDepartments = List.of(new Department());
        final List<Department> secondStageDepartments = List.of(new Department());

        when(departmentService.getAssignedDepartmentsOfMember(any())).thenReturn(departments);
        when(departmentService.getManagedDepartmentsOfDepartmentHead(any())).thenReturn(departmentHeadDepartments);
        when(departmentService.getManagedDepartmentsOfSecondStageAuthority(any())).thenReturn(secondStageDepartments);

        perform(get("/web/person/1/permissions"))
            .andExpect(model().attribute("departments", departments))
            .andExpect(model().attribute("departmentHeadDepartments", departmentHeadDepartments))
            .andExpect(model().attribute("secondStageDepartments", secondStageDepartments));
    }

    @Test
    void showPersonPermissionsUsesNewPersonUsesCorrectView() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));
        perform(get("/web/person/1/permissions"))
            .andExpect(view().name("person/person_permissions"));
    }

    @Test
    void editPersonPermissionsCorrectly() throws Exception {

        final Person person = new Person("username", "Meier", "Nina", "nina@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER));
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));
        when(personService.update(any(), any())).thenReturn(person);

        perform(post("/web/person/1/permissions")
            .param("id", "1")
            .param("permissions[0]", "USER")
            .param("permissions[1]", "OFFICE")
        );

        verify(personService).update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER, OFFICE)).withExternal(false));
    }

    @Test
    void editPersonPermissions() throws Exception {

        final Person person = new Person("username", "Meier", "Nina", "nina@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER));
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));
        when(personService.update(any(), any())).thenReturn(person);

        perform(post("/web/person/1/permissions")
            .param("id", "1")
            .param("permissions[0]", "USER")
            .param("permissions[1]", "OFFICE")
        );

        verify(personService).update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER, OFFICE)).withExternal(false));
    }

    @Test
    void ensureToSendNotificationOnGainedNewPermissions() throws Exception {

        final Person person = new Person("username", "Meier", "Nina", "nina@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER, OFFICE));

        final Person updatedPerson = new Person("username", "Meier", "Nina", "nina@example.org");
        updatedPerson.setId(1L);
        updatedPerson.setPermissions(List.of(USER, OFFICE, Role.DEPARTMENT_HEAD, Role.SECOND_STAGE_AUTHORITY));

        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));
        when(personService.update(any(), any())).thenReturn(updatedPerson);

        perform(post("/web/person/1/permissions")
            .param("id", "1")
            .param("permissions[0]", "USER")
            .param("permissions[1]", "OFFICE")
            .param("permissions[2]", "DEPARTMENT_HEAD")
            .param("permissions[3]", "SECOND_STAGE_AUTHORITY")
        );

        final ArgumentCaptor<Person> personCaptor = ArgumentCaptor.forClass(Person.class);
        @SuppressWarnings("unchecked") final ArgumentCaptor<List<PersonPermissionsRoleDto>> permissionsCaptor = ArgumentCaptor.forClass(List.class);
        verify(personMailService).sendPersonGainedMorePermissionsNotification(personCaptor.capture(), permissionsCaptor.capture());
        final Person captorPerson = personCaptor.getValue();
        assertThat(captorPerson).isEqualTo(person);

        final List<PersonPermissionsRoleDto> captorPermissions = permissionsCaptor.getValue();
        assertThat(captorPermissions).containsExactly(DEPARTMENT_HEAD, SECOND_STAGE_AUTHORITY);

        verify(personService).update(new PersonId(1L),
            PersonUpdate.ofPermissions(List.of(USER, OFFICE, Role.DEPARTMENT_HEAD, Role.SECOND_STAGE_AUTHORITY)).withExternal(false));
    }

    @Test
    void grantsAbsenceReportingAndNotifiesThePersonOfIt() throws Exception {

        final Person person = new Person("username", "Meier", "Nina", "nina@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER));

        final Person updatedPerson = new Person("username", "Meier", "Nina", "nina@example.org");
        updatedPerson.setId(1L);
        updatedPerson.setPermissions(List.of(USER, Role.APPLICATION_REPORT_VIEW, Role.SICK_NOTE_REPORT_VIEW));

        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));
        when(personService.update(any(), any())).thenReturn(updatedPerson);

        perform(post("/web/person/1/permissions")
            .param("id", "1")
            .param("permissions[0]", "USER")
            .param("permissions[1]", "ABSENCE_REPORT_VIEW")
        );

        verify(personService).update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER, Role.APPLICATION_REPORT_VIEW, Role.SICK_NOTE_REPORT_VIEW)).withExternal(false));

        @SuppressWarnings("unchecked") final ArgumentCaptor<List<PersonPermissionsRoleDto>> permissionsCaptor = ArgumentCaptor.forClass(List.class);
        verify(personMailService).sendPersonGainedMorePermissionsNotification(any(), permissionsCaptor.capture());
        assertThat(permissionsCaptor.getValue()).containsExactly(PersonPermissionsRoleDto.ABSENCE_REPORT_VIEW);
    }

    @Test
    void marksPersonAsExternal() throws Exception {

        final Person person = new Person("username", "Meier", "Nina", "nina@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER, Role.APPLICATION_REPORT_VIEW, Role.SICK_NOTE_REPORT_VIEW));

        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));
        when(personService.update(any(), any())).thenReturn(person);

        perform(post("/web/person/1/permissions")
            .param("id", "1")
            .param("external", "true")
            .param("permissions[0]", "USER")
            .param("permissions[1]", "ABSENCE_REPORT_VIEW")
        );

        verify(personService).update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER, Role.APPLICATION_REPORT_VIEW, Role.SICK_NOTE_REPORT_VIEW)).withExternal(true));
    }

    @Test
    void revokesAbsenceReporting() throws Exception {

        final Person person = new Person("username", "Meier", "Nina", "nina@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER, Role.APPLICATION_REPORT_VIEW, Role.SICK_NOTE_REPORT_VIEW));

        final Person updatedPerson = new Person("username", "Meier", "Nina", "nina@example.org");
        updatedPerson.setId(1L);
        updatedPerson.setPermissions(List.of(USER));

        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));
        when(personService.update(any(), any())).thenReturn(updatedPerson);

        perform(post("/web/person/1/permissions")
            .param("id", "1")
            .param("permissions[0]", "USER")
        );

        verify(personService).update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER)).withExternal(false));
        verify(personMailService, never()).sendPersonGainedMorePermissionsNotification(any(), any());
    }

    @Test
    void ensureNotToSendNotificationOnRemovedPermissions() throws Exception {

        final Person person = new Person("username", "Meier", "Nina", "nina@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER, OFFICE, Role.DEPARTMENT_HEAD, Role.SECOND_STAGE_AUTHORITY));

        final Person updatedPerson = new Person("username", "Meier", "Nina", "nina@example.org");
        updatedPerson.setId(1L);
        updatedPerson.setPermissions(List.of(USER, OFFICE));

        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));
        when(personService.update(any(), any())).thenReturn(updatedPerson);

        perform(post("/web/person/1/permissions")
            .param("id", "1")
            .param("permissions[0]", "USER")
            .param("permissions[1]", "OFFICE")
        );

        verify(personMailService, never()).sendPersonGainedMorePermissionsNotification(any(), any());
        verify(personService).update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER, OFFICE)).withExternal(false));
    }

    @Test
    void ensureDeactivatingPersonRemovesAllPermissions() throws Exception {

        final Person person = new Person("username", "Meier", "Nina", "nina@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER, OFFICE));

        final Person updatedPerson = new Person("username", "Meier", "Nina", "nina@example.org");
        updatedPerson.setId(1L);
        updatedPerson.setPermissions(List.of());

        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));
        when(personService.update(any(), any())).thenReturn(updatedPerson);

        perform(post("/web/person/1/permissions")
            .param("id", "1")
            .param("permissions[0]", "INACTIVE")
        );

        verify(personService).update(new PersonId(1L), PersonUpdate.ofPermissions(List.of()).withExternal(false));
        verify(personMailService, never()).sendPersonGainedMorePermissionsNotification(any(), any());
    }

    @Test
    void ensureNotToSendNotificationOnReactivation() throws Exception {

        final Person person = new Person("username", "Meier", "Nina", "nina@example.org");
        person.setId(1L);
        person.setPermissions(List.of());

        final Person updatedPerson = new Person("username", "Meier", "Nina", "nina@example.org");
        updatedPerson.setId(1L);
        updatedPerson.setPermissions(List.of(USER));

        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));
        when(personService.update(any(), any())).thenReturn(updatedPerson);

        perform(post("/web/person/1/permissions")
            .param("id", "1")
            .param("permissions[0]", "USER")
        );

        verify(personService).update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER)).withExternal(false));
        verify(personMailService, never()).sendPersonGainedMorePermissionsNotification(any(), any());
    }

    @Test
    void showPersonPermissionsCanDeactivateActivePersonByDefault() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of(USER));
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));

        perform(get("/web/person/1/permissions"))
            .andExpect(model().attribute("canDeactivatePerson", true));
    }

    @Test
    void showPersonPermissionsCannotDeactivateActivePersonWhenUiDeactivationIsDisabled() throws Exception {

        personProperties.setUiDeactivationEnabled(false);

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of(USER));
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));

        perform(get("/web/person/1/permissions"))
            .andExpect(model().attribute("canDeactivatePerson", false));
    }

    @Test
    void showPersonPermissionsLinksToCustomerPortalWhenUiDeactivationIsDisabled() throws Exception {

        personProperties.setUiDeactivationEnabled(false);
        personProperties.setCustomerPortalUrl("https://portal.example.org");

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of(USER));
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));

        perform(get("/web/person/1/permissions"))
            .andExpect(model().attribute("canDeactivatePerson", false))
            .andExpect(model().attribute("customerPortalUrl", "https://portal.example.org"));
    }

    @Test
    void showPersonPermissionsKeepsInactiveStateOfInactivePersonWhenUiDeactivationIsDisabled() throws Exception {

        personProperties.setUiDeactivationEnabled(false);

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of());
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));

        perform(get("/web/person/1/permissions"))
            .andExpect(model().attribute("canDeactivatePerson", true));
    }

    @Test
    void ensureDeactivatingActivePersonIsRejectedWhenUiDeactivationIsDisabled() throws Exception {

        personProperties.setUiDeactivationEnabled(false);
        personProperties.setCustomerPortalUrl("https://portal.example.org");

        final Person person = new Person("username", "Meier", "Nina", "nina@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER, OFFICE));
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));

        perform(post("/web/person/1/permissions")
            .param("id", "1")
            .param("permissions[0]", "INACTIVE")
        )
            .andExpect(view().name("person/person_permissions"))
            .andExpect(model().attributeHasFieldErrorCode("person", "permissions", "person.form.permissions.error.inactive.disabled"))
            .andExpect(model().attribute("canDeactivatePerson", false))
            .andExpect(model().attribute("customerPortalUrl", "https://portal.example.org"));

        verify(personService, never()).update(any(), any());
    }

    @Test
    void marksPersonAsExternalWhenUiDeactivationIsDisabled() throws Exception {

        personProperties.setUiDeactivationEnabled(false);

        final Person person = new Person("username", "Meier", "Nina", "nina@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER));

        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));
        when(personService.update(any(), any())).thenReturn(person);

        // the form sends USER as a hidden field when the person cannot be deactivated
        perform(post("/web/person/1/permissions")
            .param("id", "1")
            .param("external", "true")
            .param("permissions", "USER")
            .param("permissions", "ABSENCE_REPORT_VIEW")
        );

        verify(personService).update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER, Role.APPLICATION_REPORT_VIEW, Role.SICK_NOTE_REPORT_VIEW)).withExternal(true));
    }

    @Test
    void ensureInactivePersonCanStayInactiveWhenUiDeactivationIsDisabled() throws Exception {

        personProperties.setUiDeactivationEnabled(false);

        final Person person = new Person("username", "Meier", "Nina", "nina@example.org");
        person.setId(1L);
        person.setPermissions(List.of());
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));
        when(personService.update(any(), any())).thenReturn(person);

        perform(post("/web/person/1/permissions")
            .param("id", "1")
            .param("permissions[0]", "INACTIVE")
        )
            .andExpect(redirectedUrl("/web/person/1"));

        verify(personService).update(new PersonId(1L), PersonUpdate.ofPermissions(List.of()).withExternal(false));
    }

    @Test
    void ensureEditingPermissionsOfActivePersonWorksWhenUiDeactivationIsDisabled() throws Exception {

        personProperties.setUiDeactivationEnabled(false);

        final Person person = new Person("username", "Meier", "Nina", "nina@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER));
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));
        when(personService.update(any(), any())).thenReturn(person);

        perform(post("/web/person/1/permissions")
            .param("id", "1")
            .param("permissions[0]", "USER")
            .param("permissions[1]", "OFFICE")
        )
            .andExpect(redirectedUrl("/web/person/1"));

        verify(personService).update(new PersonId(1L), PersonUpdate.ofPermissions(List.of(USER, OFFICE)).withExternal(false));
    }

    @Test
    void editPersonPermissionsForwardsToViewIfValidationFails() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of(USER));
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));

        doAnswer(invocation -> {
            final Errors errors = invocation.getArgument(1);
            errors.rejectValue("permissions", "person.form.permissions.error.inactive");
            return null;
        }).when(validator).validate(any(), any());

        perform(post("/web/person/1/permissions"))
            .andExpect(view().name("person/person_permissions"));
    }

    @Test
    void editPersonPermissionsAddsFlashAttribute() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of(USER));
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));
        when(personService.update(any(), any())).thenReturn(person);

        perform(post("/web/person/1/permissions"))
            .andExpect(flash().attribute("updateSuccess", true));
    }

    @Test
    void editPersonPermissionsRedirectsToUpdatedPerson() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of(USER));
        when(personService.getPersonByID(1L)).thenReturn(Optional.of(person));
        when(personService.update(any(), any())).thenReturn(person);

        perform(post("/web/person/1/permissions"))
            .andExpect(status().isFound())
            .andExpect(redirectedUrl("/web/person/" + 1));
    }

    @Test
    void editPersonPermissionsThrowsUnknownPersonException() {

        when(personService.getPersonByID(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() ->
            perform(post("/web/person/1/permissions"))
        ).hasCauseInstanceOf(UnknownPersonException.class);
    }

    private static SearchContext searchContext() {
        return SearchContext.of(null, null);
    }

    private ResultActions perform(MockHttpServletRequestBuilder builder) throws Exception {
        return standaloneSetup(sut).build().perform(builder);
    }
}
