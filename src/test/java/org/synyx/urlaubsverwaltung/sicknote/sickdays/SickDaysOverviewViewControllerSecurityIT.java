package org.synyx.urlaubsverwaltung.sicknote.sickdays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.synyx.urlaubsverwaltung.SingleTenantTestContainersBase;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.Role;
import org.springframework.data.domain.PageImpl;
import org.synyx.urlaubsverwaltung.util.DateAndTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import static java.time.Month.APRIL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_REPORT_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.USER;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class SickDaysOverviewViewControllerSecurityIT extends SingleTenantTestContainersBase {

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private PersonService personService;
    @MockitoSpyBean
    private SickDaysStatisticsService sickDaysStatisticsService;

    private final DateTimeFormatter dtf = DateTimeFormatter.ofPattern(DateAndTimeFormat.DD_MM_YYYY);

    @ParameterizedTest
    @ValueSource(strings = {"USER", "APPLICATION_REPORT_VIEW"})
    void periodsSickNotesWithWrongRole(final String role) throws Exception {

        final Person person = new Person();
        person.setId(1L);
        when(personService.getSignedInUser()).thenReturn(person);

        final LocalDateTime now = LocalDateTime.now();
        perform(get("/web/sickdays")
            .with(oidcLogin().authorities(new SimpleGrantedAuthority(role)))
            .param("from", dtf.format(now))
            .param("to", dtf.format(now.plusDays(1)))
        ).andExpect(status().isForbidden());
    }

    @Test
    void ensureToHaveAccessToPeriodsSickNotesWithOfficeRole() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        when(personService.getSignedInUser()).thenReturn(person);

        final LocalDateTime now = LocalDateTime.now();
        perform(get("/web/sickdays")
            .with(oidcLogin().authorities(new SimpleGrantedAuthority("USER"), new SimpleGrantedAuthority("OFFICE")))
            .param("from", dtf.format(now))
            .param("to", dtf.format(now.plusDays(1)))
        ).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"BOSS", "SECOND_STAGE_AUTHORITY", "DEPARTMENT_HEAD"})
    void ensureToHaveAccessToPeriodsSickNotesWithSickNoteViewRoleAndManagement(final String role) throws Exception {

        final Person person = new Person();
        person.setId(1L);
        when(personService.getSignedInUser()).thenReturn(person);

        final LocalDateTime now = LocalDateTime.now();
        perform(get("/web/sickdays")
            .with(oidcLogin().authorities(new SimpleGrantedAuthority("USER"), new SimpleGrantedAuthority("SICK_NOTE_VIEW"), new SimpleGrantedAuthority(role)))
            .param("from", dtf.format(now))
            .param("to", dtf.format(now.plusDays(1)))
        ).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"SECOND_STAGE_AUTHORITY", "DEPARTMENT_HEAD"})
    void ensureToHaveAccessToPeriodsSickNotesAsManagementWithoutSickNoteViewRole(final String role) throws Exception {

        final Person person = new Person();
        person.setId(1L);
        when(personService.getSignedInUser()).thenReturn(person);

        final LocalDateTime now = LocalDateTime.now();
        perform(get("/web/sickdays")
            .with(oidcLogin().authorities(new SimpleGrantedAuthority("USER"), new SimpleGrantedAuthority(role)))
            .param("from", dtf.format(now))
            .param("to", dtf.format(now.plusDays(1)))
        ).andExpect(status().isOk());
    }

    @Test
    void ensureToHaveAccessToPeriodsSickNotesWithSickNoteReporting() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of(USER, SICK_NOTE_REPORT_VIEW));
        when(personService.getSignedInUser()).thenReturn(person);

        final LocalDateTime now = LocalDateTime.now();
        perform(get("/web/sickdays")
            .with(oidcLogin().authorities(new SimpleGrantedAuthority("USER"), new SimpleGrantedAuthority("SICK_NOTE_REPORT_VIEW")))
            .param("from", dtf.format(now))
            .param("to", dtf.format(now.plusDays(1)))
        ).andExpect(status().isOk());
    }

    @Test
    void ensureBemFilterIsForbiddenForPersonsWithSickNoteReporting() throws Exception {

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of(USER, SICK_NOTE_REPORT_VIEW));
        when(personService.getSignedInUser()).thenReturn(person);

        perform(get("/web/sickdays")
            .with(oidcLogin().authorities(new SimpleGrantedAuthority("USER"), new SimpleGrantedAuthority("SICK_NOTE_REPORT_VIEW")))
            .param("bem", "true")
        ).andExpect(status().isForbidden());
    }

    @Test
    void ensureOfficeSeesThePersonsEligibleForBemWithReasonAndSince() throws Exception {

        final Person office = new Person();
        office.setId(1L);
        office.setPermissions(List.of(USER, OFFICE));
        when(personService.getSignedInUser()).thenReturn(office);

        final Person anna = new Person("anna", "Doe", "Anna", "anna@example.org");
        anna.setId(2L);
        final LocalDate since = LocalDate.of(2026, APRIL, 13);
        final BemEligibility bemEligibility = new BemEligibility(43, since, new BigDecimal("6.2"), since);
        final SickDaysDetailedStatistics statistics = new SickDaysDetailedStatistics("", anna, List.of(), List.of(), bemEligibility);
        doReturn(new PageImpl<>(List.of(statistics))).when(sickDaysStatisticsService).getAllBemEligible(eq(office), any(), any(), any());

        final String content = perform(get("/web/sickdays")
            .with(oidcLogin().authorities(new SimpleGrantedAuthority("USER"), new SimpleGrantedAuthority("OFFICE")))
            .locale(Locale.GERMAN)
            .param("bem", "true")
            .param("from", "01.01.2024")
            .param("to", "01.12.2026")
        ).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(content)
            .contains("BEM-berechtigt seit")
            .contains("längste Krankheit am Stück: 43 Kalendertage")
            .contains("insgesamt: 6,2 Wochen")
            .contains("BEM-berechtigt ist, wer in den letzten zwölf Monaten länger als sechs Wochen arbeitsunfähig war")
            .contains("https://focus-shift.de/hilfe/urlaubsverwaltung/krankmeldungen/#wer-ist-bem-berechtigt")
            .contains("Der Zeitraum ist länger als zwölf Monate.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"BOSS", "DEPARTMENT_HEAD", "SECOND_STAGE_AUTHORITY", "SICK_NOTE_VIEW"})
    void ensureBemFilterIsForbiddenForPersonsWithoutOfficeRole(final String role) throws Exception {

        final Person person = new Person();
        person.setId(1L);
        person.setPermissions(List.of(USER, SICK_NOTE_VIEW, Role.valueOf(role)));
        when(personService.getSignedInUser()).thenReturn(person);

        perform(get("/web/sickdays")
            .with(oidcLogin().authorities(new SimpleGrantedAuthority("USER"), new SimpleGrantedAuthority("SICK_NOTE_VIEW"), new SimpleGrantedAuthority(role)))
            .param("bem", "true")
        ).andExpect(status().isForbidden());

        verifyNoInteractions(sickDaysStatisticsService);
    }

    private ResultActions perform(MockHttpServletRequestBuilder builder) throws Exception {
        return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build().perform(builder);
    }
}
