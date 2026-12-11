package org.synyx.urlaubsverwaltung.sicknote.statistics;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.synyx.urlaubsverwaltung.SingleTenantTestContainersBase;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.Role;

import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

/**
 * Verifies that {@code @PreAuthorize} on {@link SickNoteStatisticsViewController} lets exactly the permitted roles
 * see the sick note statistics.
 */
@SpringBootTest
class SickNoteStatisticsViewControllerSecurityIT extends SingleTenantTestContainersBase {

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private PersonService personService;

    @ParameterizedTest
    @ValueSource(strings = {"USER", "APPLICATION_REPORT_VIEW"})
    void ensureNoAccessForRolesWithoutPermission(final String role) throws Exception {

        perform(get("/web/sicknote/statistics")
            .with(oidcLogin().authorities(new SimpleGrantedAuthority(role)))
        ).andExpect(status().isForbidden());

        verifyNoInteractions(personService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OFFICE", "SICK_NOTE_VIEW", "DEPARTMENT_HEAD", "SECOND_STAGE_AUTHORITY", "SICK_NOTE_REPORT_VIEW"})
    void ensureAccessForPermittedRoles(final String role) throws Exception {

        final Person person = new Person("user", "Reichenbach", "Marie", "person@example.org");
        person.setId(1L);
        person.setPermissions(List.of(USER, Role.valueOf(role)));
        when(personService.getSignedInUser()).thenReturn(person);

        perform(get("/web/sicknote/statistics")
            .with(oidcLogin().authorities(new SimpleGrantedAuthority("USER"), new SimpleGrantedAuthority(role)))
        )
            .andExpect(status().isOk())
            .andExpect(view().name("sicknote/sick_notes_statistics"));
    }

    private ResultActions perform(MockHttpServletRequestBuilder builder) throws Exception {
        return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build().perform(builder);
    }
}
