package org.synyx.urlaubsverwaltung.application.export;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.synyx.urlaubsverwaltung.SingleTenantTestContainersBase;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies that {@code @PreAuthorize} on {@link ApplicationForLeaveExportViewController} lets exactly the permitted
 * roles download the CSV export of the absences.
 */
@SpringBootTest
class ApplicationForLeaveExportViewControllerSecurityIT extends SingleTenantTestContainersBase {

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private PersonService personService;
    @MockitoBean
    private ApplicationForLeaveExportService applicationForLeaveExportService;

    @ParameterizedTest
    @ValueSource(strings = {"USER", "SICK_NOTE_REPORT_VIEW"})
    void ensureNoDownloadForRolesWithoutPermission(final String role) throws Exception {

        // resolving the pageable argument reads the signed-in user before the authorization check
        final Person person = new Person("user", "Reichenbach", "Marie", "person@example.org");
        person.setId(1L);
        when(personService.getSignedInUser()).thenReturn(person);

        perform(get("/web/application/export")
            .with(oidcLogin().authorities(new SimpleGrantedAuthority(role)))
        ).andExpect(status().isForbidden());

        verifyNoInteractions(applicationForLeaveExportService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OFFICE", "BOSS", "DEPARTMENT_HEAD", "SECOND_STAGE_AUTHORITY", "APPLICATION_REPORT_VIEW"})
    void ensureDownloadForPermittedRoles(final String role) throws Exception {

        final Person person = new Person("user", "Reichenbach", "Marie", "person@example.org");
        person.setId(1L);
        when(personService.getSignedInUser()).thenReturn(person);
        when(applicationForLeaveExportService.getAll(eq(person), any(), any(), any())).thenReturn(Page.empty());

        perform(get("/web/application/export")
            .with(oidcLogin().authorities(new SimpleGrantedAuthority("USER"), new SimpleGrantedAuthority(role)))
        )
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith("text/csv"));
    }

    private ResultActions perform(MockHttpServletRequestBuilder builder) throws Exception {
        return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build().perform(builder);
    }
}
