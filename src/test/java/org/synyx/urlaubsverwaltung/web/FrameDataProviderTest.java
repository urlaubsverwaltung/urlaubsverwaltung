package org.synyx.urlaubsverwaltung.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.servlet.ModelAndView;
import org.synyx.urlaubsverwaltung.department.DepartmentService;
import org.synyx.urlaubsverwaltung.overtime.OvertimePermissionEvaluator;
import org.synyx.urlaubsverwaltung.overtime.OvertimeSettings;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.Role;
import org.synyx.urlaubsverwaltung.person.settings.AvatarSettings;
import org.synyx.urlaubsverwaltung.settings.Settings;
import org.synyx.urlaubsverwaltung.settings.SettingsService;
import org.synyx.urlaubsverwaltung.sicknote.settings.SickNoteSettings;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNotePermissionEvaluator;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.person.Role.APPLICATION_REPORT_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.BOSS;
import static org.synyx.urlaubsverwaltung.person.Role.DEPARTMENT_HEAD;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.SECOND_STAGE_AUTHORITY;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_ADD;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_REPORT_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

@ExtendWith(MockitoExtension.class)
class FrameDataProviderTest {

    private FrameDataProvider sut;

    @Mock
    private PersonService personService;
    @Mock
    private SettingsService settingsService;

    @BeforeEach
    void setUp() {
        sut = new FrameDataProvider(personService, settingsService,
            new SickNotePermissionEvaluator(mock(DepartmentService.class), settingsService),
            new OvertimePermissionEvaluator(mock(DepartmentService.class), settingsService), new MenuProperties(), "version");
    }

    @Test
    void postHandleWithoutSignedInUserModel() {
        mockSettings(true, false, true, false);

        final Person person = new Person();
        person.setId(10L);
        person.setFirstName("Marie");
        person.setLastName("Reichenbach");
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap()).containsEntry("menuGravatarUrl", "https://gravatar.com/avatar/f651d5c5f6f68c5b13f2846da4ea544b");
        assertThat(modelAndView.getModelMap()).containsEntry("userId", 10L);
        assertThat(modelAndView.getModelMap()).containsEntry("userExternal", false);
        assertThat(modelAndView.getModelMap()).containsEntry("userFirstName", "Marie");
        assertThat(modelAndView.getModelMap()).containsEntry("userLastName", "Reichenbach");
    }

    @Test
    void postHandleNavigationAccessForBoss() {
        mockSettings(true, false, true, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, BOSS, SICK_NOTE_VIEW));
        person.setFirstName("Marie");
        person.setLastName("Reichenbach");
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isNotNull()
            .isInstanceOfSatisfying(NavigationDto.class, dto -> {
                assertThat(dto.favorites()).containsExactly(
                    createApplicationLink(),
                    createOvertimeLink()
                );
                assertThat(dto.basic()).containsExactly(
                    basicOverviewLink(10L),
                    basicApplicationLink(),
                    basicAbsenceOverviewLink(),
                    basicAbsenceLink(),
                    basicSickNoteLink(),
                    basicOvertimeLink()
                );
                assertThat(dto.company()).containsExactly(
                    companyOverviewLink(),
                    companyPersonLink(),
                    companyDepartmentLink(),
                    companyBlackoutPeriodLink(),
                    companyCompanyClosureLink(),
                    companyApplicationsLink(),
                    companySickNoteLink(),
                    companyOvertimeLink()
                );
                assertThat(dto.settings()).isEmpty();
            });
    }

    @Test
    void postHandleCompanyOvertimeStatisticsLinkForOffice() {
        mockSettings(true, false, false, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, OFFICE));
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        sut.postHandle(new MockHttpServletRequest(), null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isInstanceOfSatisfying(NavigationDto.class, dto ->
                assertThat(dto.company()).contains(companyOvertimeLink()));
    }

    @Test
    void postHandleCompanyOvertimeStatisticsLinkIsActiveOnStatisticsPage() {
        mockSettings(true, false, false, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, OFFICE));
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/web/overtime/statistics");
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isInstanceOfSatisfying(NavigationDto.class, dto ->
                assertThat(dto.company()).contains(companyOvertimeLink(true)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/web/company-closure", "/web/company-closure/new", "/web/company-closure/12-24/edit", "/web/company-closure/12-24"})
    void postHandleCompanyClosureLinkIsActiveOnCompanyClosurePages(String requestUri) {
        mockSettings(false, false, false, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, OFFICE));
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(requestUri);
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isInstanceOfSatisfying(NavigationDto.class, dto ->
                assertThat(dto.company()).contains(companyCompanyClosureLink(true)));
    }

    @Test
    void postHandleCompanyClosureLinkIsNotActiveOnPagesStartingWithTheSameName() {
        mockSettings(false, false, false, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, OFFICE));
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/web/company-closures");
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isInstanceOfSatisfying(NavigationDto.class, dto ->
                assertThat(dto.company()).contains(companyCompanyClosureLink(false)));
    }

    @Test
    void postHandleNoCompanyOvertimeStatisticsLinkWhenOvertimeFeatureIsDeactivated() {
        mockSettings(false, false, false, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, OFFICE));
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        sut.postHandle(new MockHttpServletRequest(), null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isInstanceOfSatisfying(NavigationDto.class, dto ->
                assertThat(dto.company()).isNotEmpty().doesNotContain(companyOvertimeLink(), companyOvertimeLink(true)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"DEPARTMENT_HEAD", "SECOND_STAGE_AUTHORITY"})
    void postHandleCompanyOvertimeStatisticsLinkForDepartmentRoles(final String role) {
        mockSettings(true, false, false, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, Role.valueOf(role)));
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        sut.postHandle(new MockHttpServletRequest(), null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isInstanceOfSatisfying(NavigationDto.class, dto ->
                assertThat(dto.company()).contains(companyOvertimeLink()));
    }

    @Test
    void postHandleCompanyApplicationsRootAndOverviewActiveWhenOverviewPath() {
        mockSettings(true, false, false, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, OFFICE));
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/web/application/statistics");
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isInstanceOfSatisfying(NavigationDto.class, dto ->
                assertThat(dto.company()).contains(companyApplicationsLink(true, true, false)));
    }

    @Test
    void postHandleCompanyApplicationsRootAndStatisticsActiveWhenStatisticsPath() {
        mockSettings(true, false, false, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, OFFICE));
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/web/absence/statistics");
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isInstanceOfSatisfying(NavigationDto.class, dto ->
                assertThat(dto.company()).contains(companyApplicationsLink(true, false, true)));
    }

    @Test
    void postHandleNoCompanyLinksForUserRole() {
        mockSettings(true, false, false, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER));
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        sut.postHandle(new MockHttpServletRequest(), null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isInstanceOfSatisfying(NavigationDto.class, dto ->
                assertThat(dto.company()).isEmpty());
    }

    @Test
    void postHandleNavigationAccessForApplicationReporting() {
        mockSettings(true, false, false, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, APPLICATION_REPORT_VIEW));
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        sut.postHandle(new MockHttpServletRequest(), null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isInstanceOfSatisfying(NavigationDto.class, dto -> {
                assertThat(dto.company()).containsExactly(
                    companyApplicationsLink()
                );
                assertThat(dto.settings()).isEmpty();
            });
    }

    @Test
    void postHandleNavigationOfExternalPersonHasNothingOfItsOwn() {
        mockSettings(true, false, false, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, APPLICATION_REPORT_VIEW, SICK_NOTE_REPORT_VIEW));
        person.setExternal(true);
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        sut.postHandle(new MockHttpServletRequest(), null, null, modelAndView);

        assertThat(modelAndView.getModelMap()).containsEntry("userExternal", true);
        assertThat(modelAndView.getModelMap().get("navigation"))
            .isInstanceOfSatisfying(NavigationDto.class, dto -> {
                assertThat(dto.favorites()).isEmpty();
                assertThat(dto.basic()).isEmpty();
                assertThat(dto.company()).extracting(NavigationItemDto::getId)
                    .containsExactly("company-application-link", "company-sicknote-link");
                assertThat(dto.settings()).isEmpty();
            });
    }

    @Test
    void postHandleNavigationAccessForSickNoteReporting() {
        mockSettings(true, false, false, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, SICK_NOTE_REPORT_VIEW));
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        sut.postHandle(new MockHttpServletRequest(), null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isInstanceOfSatisfying(NavigationDto.class, dto -> {
                assertThat(dto.company()).containsExactly(
                    companySickNoteLink()
                );
                assertThat(dto.settings()).isEmpty();
            });
    }

    @Test
    void postHandleNavigationAccessForBossAndSickNoteAdd() {
        mockSettings(true, false, true, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, BOSS, SICK_NOTE_VIEW, SICK_NOTE_ADD));
        person.setFirstName("Marie");
        person.setLastName("Reichenbach");
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        sut.postHandle(request, null, null, modelAndView);
    }

    @Test
    void postHandleNavigationAccessForOffice() {
        mockSettings(true, false, true, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, OFFICE));
        person.setFirstName("Marie");
        person.setLastName("Reichenbach");
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isNotNull()
            .isInstanceOf(NavigationDto.class)
            .isInstanceOfSatisfying(NavigationDto.class, dto -> {
                assertThat(dto.favorites()).containsExactly(
                    createApplicationLink(),
                    createSickNoteLink(),
                    createOvertimeLink()
                );
                assertThat(dto.basic()).containsExactly(
                    basicOverviewLink(10L),
                    basicApplicationLink(),
                    basicAbsenceOverviewLink(),
                    basicAbsenceLink(),
                    basicSickNoteLink(),
                    basicOvertimeLink()
                );
                assertThat(dto.company()).containsExactly(
                    companyOverviewLink(),
                    companyPersonLink(),
                    companyDepartmentLink(),
                    companyBlackoutPeriodLink(),
                    companyCompanyClosureLink(),
                    companyApplicationsLink(),
                    companySickNoteLink(),
                    companyOvertimeLink()
                );
                assertThat(dto.settings()).containsExactlyElementsOf(settingsLinks());
            });
    }

    @Test
    void postHandleNavigationAccessForDepartmentHead() {
        mockSettings(true, false, true, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, DEPARTMENT_HEAD, SICK_NOTE_VIEW));
        person.setFirstName("Marie");
        person.setLastName("Reichenbach");
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isNotNull()
            .isInstanceOf(NavigationDto.class)
            .isInstanceOfSatisfying(NavigationDto.class, dto -> {
                assertThat(dto.favorites()).containsExactly(
                    createApplicationLink(),
                    createOvertimeLink()
                );
                assertThat(dto.basic()).containsExactly(
                    basicOverviewLink(10L),
                    basicApplicationLink(),
                    basicAbsenceOverviewLink(),
                    basicAbsenceLink(),
                    basicSickNoteLink(),
                    basicOvertimeLink()
                );
                assertThat(dto.company()).containsExactly(
                    companyPersonLink(),
                    companyApplicationsLink(),
                    companySickNoteLink(),
                    companyOvertimeLink()
                );
                assertThat(dto.settings()).isEmpty();
            });
    }

    @Test
    void postHandleNavigationAccessForDepartmentHeadAndSickNoteAdd() {
        mockSettings(true, false, true, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, DEPARTMENT_HEAD, SICK_NOTE_VIEW, SICK_NOTE_ADD));
        person.setFirstName("Marie");
        person.setLastName("Reichenbach");
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isNotNull()
            .isInstanceOf(NavigationDto.class)
            .isInstanceOfSatisfying(NavigationDto.class, dto -> {
                assertThat(dto.favorites()).containsExactly(
                    createApplicationLink(),
                    createSickNoteLink(),
                    createOvertimeLink()
                );
                assertThat(dto.basic()).containsExactly(
                    basicOverviewLink(10L),
                    basicApplicationLink(),
                    basicAbsenceOverviewLink(),
                    basicAbsenceLink(),
                    basicSickNoteLink(),
                    basicOvertimeLink()
                );
                assertThat(dto.company()).containsExactly(
                    companyPersonLink(),
                    companyApplicationsLink(),
                    companySickNoteLink(),
                    companyOvertimeLink()
                );
                assertThat(dto.settings()).isEmpty();
            });
    }

    @Test
    void postHandleNavigationAccessForSecondStageAuthority() {
        mockSettings(true, false, true, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, SECOND_STAGE_AUTHORITY, SICK_NOTE_VIEW));
        person.setFirstName("Marie");
        person.setLastName("Reichenbach");
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isNotNull()
            .isInstanceOf(NavigationDto.class)
            .isInstanceOfSatisfying(NavigationDto.class, dto -> {
                assertThat(dto.favorites()).containsExactly(
                    createApplicationLink(),
                    createOvertimeLink()
                );
                assertThat(dto.basic()).containsExactly(
                    basicOverviewLink(10L),
                    basicApplicationLink(),
                    basicAbsenceOverviewLink(),
                    basicAbsenceLink(),
                    basicSickNoteLink(),
                    basicOvertimeLink()
                );
                assertThat(dto.company()).containsExactly(
                    companyPersonLink(),
                    companyApplicationsLink(),
                    companySickNoteLink(),
                    companyOvertimeLink()
                );
                assertThat(dto.settings()).isEmpty();
            });
    }

    @Test
    void postHandleNavigationAccessForSecondStageAuthorityAndSickNoteAdd() {
        mockSettings(true, false, true, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER, SECOND_STAGE_AUTHORITY, SICK_NOTE_VIEW, SICK_NOTE_ADD));
        person.setFirstName("Marie");
        person.setLastName("Reichenbach");
        person.setEmail("person@example.org");
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isNotNull()
            .isInstanceOf(NavigationDto.class)
            .isInstanceOfSatisfying(NavigationDto.class, dto -> {
                assertThat(dto.favorites()).containsExactly(
                    createApplicationLink(),
                    createSickNoteLink(),
                    createOvertimeLink()
                );
                assertThat(dto.basic()).containsExactly(
                    basicOverviewLink(10L),
                    basicApplicationLink(),
                    basicAbsenceOverviewLink(),
                    basicAbsenceLink(),
                    basicSickNoteLink(),
                    basicOvertimeLink()
                );
                assertThat(dto.company()).containsExactly(
                    companyPersonLink(),
                    companyApplicationsLink(),
                    companySickNoteLink(),
                    companyOvertimeLink()
                );
                assertThat(dto.settings()).isEmpty();
            });
    }

    @Test
    void postHandleWithSignedInUserModel() {
        mockSettings(true, false, true, false);

        final Person person = new Person();
        person.setEmail("person@example.org");

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");
        modelAndView.getModelMap().addAttribute("signedInUser", person);

        final MockHttpServletRequest request = new MockHttpServletRequest();
        sut.postHandle(request, null, null, modelAndView);
        assertThat(modelAndView.getModelMap()).containsEntry("menuGravatarUrl", "https://gravatar.com/avatar/f651d5c5f6f68c5b13f2846da4ea544b");

        verifyNoMoreInteractions(personService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"forward::view-name", "redirect::view-name"})
    @NullSource
    void postHandleDoNotAddGravatar(String viewName) {

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName(viewName);

        final MockHttpServletRequest request = new MockHttpServletRequest();
        sut.postHandle(request, null, null, modelAndView);
        assertThat(modelAndView.getModelMap().get("menuGravatarUrl")).isNull();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void ensureOvertimeIsSetForOfficeWhenFeatureEnabledAnd(boolean privilegedOnly) {
        mockSettings(true, privilegedOnly, true, false);

        final Person person = new Person();
        person.setPermissions(List.of(OFFICE));
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isNotNull()
            .isInstanceOfSatisfying(NavigationDto.class, dto -> assertThat(dto.favorites()).contains(createOvertimeLink()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void ensureOvertimeNotSetForOfficeWhenFeatureDisabledAnd(boolean privilegedOnly) {
        mockSettings(false, privilegedOnly, true, false);

        final Person person = new Person();
        person.setPermissions(List.of(OFFICE));
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isNotNull()
            .isInstanceOf(NavigationDto.class)
            .isInstanceOfSatisfying(NavigationDto.class, dto -> assertThat(dto.favorites()).doesNotContain(createOvertimeLink()));
    }

    @Test
    void ensureOvertimeItemIsEnabledWhenOvertimeIsRestrictedToPrivileged() {
        mockSettings(true, true, true, false);

        final Person person = new Person();
        person.setPermissions(List.of(USER));
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isNotNull()
            .isInstanceOfSatisfying(NavigationDto.class, dto -> {
                assertThat(dto.favorites()).doesNotContain(createOvertimeLink());
                assertThat(dto.basic()).contains(basicOvertimeLink());
            });
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void ensureAvatarSettingsIsInModel(boolean gravatarEnabled) {
        mockSettings(false, false, gravatarEnabled, false);

        final Person person = new Person();
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap()).containsEntry("gravatarEnabled", gravatarEnabled);
    }

    // Tests for applications navigation with sub-items (overview and statistics)
    @Test
    void ensureApplicationsRootAndOverviewActiveWhenMyApplicationsPath() {
        mockSettings(true, false, true, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER));
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/web/persons/me/applications");
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isNotNull()
            .isInstanceOfSatisfying(NavigationDto.class, dto -> assertThat(dto.basic()).contains(basicAbsenceLink(true, true, false)));
    }

    @Test
    void ensureApplicationsRootAndStatisticsActiveWhenStatisticsPath() {
        mockSettings(true, false, true, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER));
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/web/persons/me/applications/statistics");
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isNotNull()
            .isInstanceOfSatisfying(NavigationDto.class, dto -> assertThat(dto.basic()).contains(basicAbsenceLink(true, false, true)));
    }

    @Test
    void ensureApplicationsRootActiveWhenPersonApplicationsPath() {
        mockSettings(true, false, true, false);

        final Person person = new Person();
        person.setId(42L);
        person.setPermissions(List.of(USER));
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/web/persons/123/applications");
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isNotNull()
            .isInstanceOfSatisfying(NavigationDto.class, dto -> assertThat(dto.basic()).contains(basicAbsenceLink(true, true, false)));
    }

    @Test
    void ensureApplicationsRootAndSubItemsInactiveWhenOtherPath() {
        mockSettings(true, false, true, false);

        final Person person = new Person();
        person.setId(10L);
        person.setPermissions(List.of(USER));
        when(personService.getSignedInUser()).thenReturn(person);

        final ModelAndView modelAndView = new ModelAndView();
        modelAndView.setViewName("someView");

        final MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/web/some-other-path");
        sut.postHandle(request, null, null, modelAndView);

        assertThat(modelAndView.getModelMap().get("navigation"))
            .isNotNull()
            .isInstanceOfSatisfying(NavigationDto.class, dto -> assertThat(dto.basic()).contains(basicAbsenceLink(false, false, false)));
    }

    private static NavigationItemDto createApplicationLink() {
        return createApplicationLink(false);
    }

    private static NavigationItemDto createApplicationLink(boolean active) {
        return new NavigationItemDto("create-application-link", "/web/application/new", "nav.quick.absence", "", active, "create-application-link");
    }

    private static NavigationItemDto createSickNoteLink() {
        return createSickNoteLink(false);
    }

    private static NavigationItemDto createSickNoteLink(boolean active) {
        return new NavigationItemDto("create-sicknote-link", "/web/sicknote/new", "nav.quick.sicknote", "", active, "create-sicknote-link");
    }

    private static NavigationItemDto createOvertimeLink() {
        return createOvertimeLink(false);
    }

    private static NavigationItemDto createOvertimeLink(boolean active) {
        return new NavigationItemDto("create-overtime-link", "/web/overtime/new", "nav.quick.overtime", "", active, "create-overtime-link");
    }

    private static NavigationItemDto basicOverviewLink(long userId) {
        return basicOverviewLink(userId, false);
    }

    private static NavigationItemDto basicOverviewLink(long userId, boolean active) {
        return new NavigationItemDto("basic-overview-link", "/web/person/%d/overview".formatted(userId), "nav.basic.overview", "house", active);
    }

    private static NavigationItemDto basicApplicationLink() {
        return basicApplicationLink(false);
    }

    private static NavigationItemDto basicApplicationLink(boolean active) {
        return new NavigationItemDto("basic-application-link", "/web/application", "nav.basic.absence-todos", "list-todo", active);
    }

    private static NavigationItemDto basicAbsenceOverviewLink() {
        return basicAbsenceOverviewLink(false);
    }

    private static NavigationItemDto basicAbsenceOverviewLink(boolean active) {
        return new NavigationItemDto("basic-absence-overview-link", "/web/absences", "nav.basic.absence-overview", "calendar-range", active);
    }

    private static NavigationItemDto basicAbsenceLink() {
        return basicAbsenceLink(false, false, false);
    }

    private static NavigationItemDto basicAbsenceLink(boolean rootActive, boolean overviewActive, boolean statisticsActive) {
        return new NavigationItemDto("basic-absence-link", "/web/persons/me/applications", "nav.basic.my-absences", "sun", rootActive)
            .withSubItems(List.of(
                new NavigationItemDto("basic-absence-overview-link", "/web/persons/me/applications", "nav.basic.my-absences.overview", "", overviewActive),
                new NavigationItemDto("basic-absence-statistics-link", "/web/persons/me/applications/statistics", "nav.basic.my-absences.statistics", "", statisticsActive)
            ));
    }

    private static NavigationItemDto basicSickNoteLink() {
        return basicSickNoteLink(false);
    }

    private static NavigationItemDto basicSickNoteLink(boolean active) {
        return new NavigationItemDto("basic-sicknote-link", "/web/persons/me/sicknotes", "nav.basic.my-sicknotes", "briefcase-medical", active);
    }

    private static NavigationItemDto basicOvertimeLink() {
        return basicOvertimeLink(false);
    }

    private static NavigationItemDto basicOvertimeLink(boolean active) {
        return new NavigationItemDto("basic-overtime-link", "/web/overtime", "nav.basic.my-overtimes", "clock-arrow-up", active);
    }

    private static NavigationItemDto companyOverviewLink() {
        return companyOverviewLink(false);
    }

    private static NavigationItemDto companyOverviewLink(boolean active) {
        return new NavigationItemDto("company-overview-link", "/web/company/overview", "nav.company.overview", "activity", active);
    }

    private static NavigationItemDto companyPersonLink() {
        return companyPersonLink(false);
    }

    private static NavigationItemDto companyPersonLink(boolean active) {
        return new NavigationItemDto("company-person-link", "/web/person", "nav.company.staff", "user", active, "navigation-persons-link");
    }

    private static NavigationItemDto companyApplicationsLink() {
        return companyApplicationsLink(false, false, false);
    }

    private static NavigationItemDto companyApplicationsLink(boolean rootActive, boolean overviewActive, boolean statisticsActive) {
        return new NavigationItemDto("company-application-link", "/web/application/statistics", "nav.company.applications", "sun", rootActive, "navigation-applications-link")
            .withSubItems(List.of(
                new NavigationItemDto("company-application-overview-link", "/web/application/statistics", "nav.company.applications.overview", "", overviewActive),
                new NavigationItemDto("company-application-statistics-link", "/web/absence/statistics", "nav.company.applications.statistics", "", statisticsActive, "navigation-applications-statistics-link")
            ));
    }

    private static NavigationItemDto companyDepartmentLink() {
        return companyDepartmentLink(false);
    }

    private static NavigationItemDto companyDepartmentLink(boolean active) {
        return new NavigationItemDto("company-department-link", "/web/department", "nav.company.departments", "users", active);
    }

    private static NavigationItemDto companyBlackoutPeriodLink() {
        return companyBlackoutPeriodLink(false);
    }

    private static NavigationItemDto companyBlackoutPeriodLink(boolean active) {
        return new NavigationItemDto("company-blackoutperiod-link", "/web/blackoutperiod", "nav.company.blackoutperiods", "lock", active);
    }

    private static NavigationItemDto companyCompanyClosureLink() {
        return companyCompanyClosureLink(false);
    }

    private static NavigationItemDto companyCompanyClosureLink(boolean active) {
        return new NavigationItemDto("company-companyclosure-link", "/web/company-closure", "nav.company.company-closures", "calendar", active);
    }

    private static NavigationItemDto companyOvertimeLink() {
        return companyOvertimeLink(false);
    }

    private static NavigationItemDto companyOvertimeLink(boolean active) {
        return new NavigationItemDto("company-overtime-link", "/web/overtime/statistics", "nav.company.overtimes", "clock-arrow-up", active);
    }

    private static NavigationItemDto companySickNoteLink() {
        return companySickNoteLink(false);
    }

    private static NavigationItemDto companySickNoteLink(boolean active) {
        return new NavigationItemDto("company-sicknote-link", "/web/sickdays", "nav.company.sicknotes", "briefcase-medical", active, "navigation-sick-notes-link")
            .withSubItems(
                List.of(
                    new NavigationItemDto("company-sicknote-overview-link", "/web/sickdays", "nav.company.sicknotes.overview", "", active),
                    new NavigationItemDto("company-sicknote-statistics-link", "/web/sicknote/statistics", "nav.company.sicknotes.statistics", "", false, "navigation-sick-notes-statistics-link")
                )
            );
    }

    private static List<NavigationItemDto> settingsLinks() {
        return List.of(
            new NavigationItemDto("settings-absence-link", "/web/settings/absences", "nav.settings.absence", "calendar-cog", false, "settings-absence-link"),
            new NavigationItemDto("settings-absencetypes-link", "/web/settings/absence-types", "nav.settings.absenceTypes", "calendar-cog", false, "settings-absencetypes-link"),
            new NavigationItemDto("settings-overtime-link", "/web/settings/overtime", "nav.settings.overtime", "clock-cog", false, "settings-overtime-link"),
            new NavigationItemDto("settings-public-holiday-link", "/web/settings/public-holidays", "nav.settings.publicHolidays", "calendar-cog", false, "settings-public-holiday-link"),
            new NavigationItemDto("settings-holiday-account-link", "/web/settings/account", "nav.settings.account", "user-cog", false, "settings-holiday-account-link"),
            new NavigationItemDto("settings-avatar-link", "/web/settings/avatar", "nav.settings.avatar", "user-cog", false, "settings-avatar-link"),
            new NavigationItemDto("settings-calendar-link", "/web/settings/calendar", "nav.settings.calendar", "calendar-cog", false, "settings-calendar-link"),
            new NavigationItemDto("settings-calendar-sync-link", "/web/settings/calendar-sync", "nav.settings.calendarSync", "calendar-cog", false, "settings-calendar-sync-link")
        );
    }

    private void mockSettings(boolean overtimeFeatureActive, boolean overtimeWritePrivilegedOnly, boolean gravatarEnabled, boolean submitSicknotesEnabled) {
        final OvertimeSettings overtimeSettings = new OvertimeSettings();
        overtimeSettings.setOvertimeActive(overtimeFeatureActive);
        overtimeSettings.setOvertimeWritePrivilegedOnly(overtimeWritePrivilegedOnly);

        final AvatarSettings avatarSettings = new AvatarSettings();
        avatarSettings.setGravatarEnabled(gravatarEnabled);

        final SickNoteSettings sickNoteSettings = new SickNoteSettings();
        sickNoteSettings.setUserIsAllowedToSubmitSickNotes(submitSicknotesEnabled);

        final Settings settings = new Settings();
        settings.setOvertimeSettings(overtimeSettings);
        settings.setAvatarSettings(avatarSettings);
        settings.setSickNoteSettings(sickNoteSettings);

        when(settingsService.getSettings()).thenReturn(settings);
    }
}
