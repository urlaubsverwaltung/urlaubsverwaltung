package org.synyx.urlaubsverwaltung.sicknote.sickdays;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.synyx.urlaubsverwaltung.SingleTenantTestContainersBase;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.reporting.ReportingPersonService;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_REPORT_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

/**
 * The page lists persons whose overview the signed-in user may not open, see
 * {@link ReportingPersonService#getIdsOfPersonsWithOverview}. Their names must not link to it.
 */
@SpringBootTest
class SickDaysOverviewPersonLinksIT extends SingleTenantTestContainersBase {

    private static final String OVERVIEW_OF_LISTED_PERSON = "/web/person/2/overview";

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private PersonService personService;
    @MockitoBean
    private ReportingPersonService reportingPersonService;
    @MockitoBean
    private SickDaysStatisticsService sickDaysStatisticsService;

    @Test
    void linksThePersonWhoseOverviewTheSignedInUserMayOpen() throws Exception {

        final Person signedInUser = givenSignedInUserWithSickNoteReporting();
        final Person listedPerson = givenListedPerson();
        when(reportingPersonService.getIdsOfPersonsWithOverview(signedInUser, List.of(listedPerson))).thenReturn(Set.of(2L));

        final String html = renderPage();

        assertThat(html).contains(OVERVIEW_OF_LISTED_PERSON).contains("Marlene");
    }

    @Test
    void showsThePersonWithoutLinkWhenTheSignedInUserMayNotOpenTheOverview() throws Exception {

        final Person signedInUser = givenSignedInUserWithSickNoteReporting();
        final Person listedPerson = givenListedPerson();
        when(reportingPersonService.getIdsOfPersonsWithOverview(signedInUser, List.of(listedPerson))).thenReturn(Set.of());

        final String html = renderPage();

        assertThat(html).doesNotContain(OVERVIEW_OF_LISTED_PERSON).contains("Marlene");
    }

    private Person givenSignedInUserWithSickNoteReporting() {
        final Person signedInUser = new Person("reporting", "Reporting", "Rita", "reporting@example.org");
        signedInUser.setId(1L);
        signedInUser.setPermissions(List.of(USER, SICK_NOTE_REPORT_VIEW));
        when(personService.getSignedInUser()).thenReturn(signedInUser);
        return signedInUser;
    }

    private Person givenListedPerson() {
        final Person listedPerson = new Person("muster", "Muster", "Marlene", "muster@example.org");
        listedPerson.setId(2L);
        listedPerson.setPermissions(List.of(USER));
        final SickDaysDetailedStatistics statistic = new SickDaysDetailedStatistics("42", listedPerson, List.of(), List.of());
        when(sickDaysStatisticsService.getAll(any(), any(), any(), any())).thenReturn(new PageImpl<>(List.of(statistic)));
        return listedPerson;
    }

    private String renderPage() throws Exception {
        return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build()
            .perform(get("/web/sickdays")
                .with(oidcLogin().authorities(new SimpleGrantedAuthority("USER"), new SimpleGrantedAuthority("SICK_NOTE_REPORT_VIEW"))))
            .andReturn()
            .getResponse()
            .getContentAsString();
    }
}
