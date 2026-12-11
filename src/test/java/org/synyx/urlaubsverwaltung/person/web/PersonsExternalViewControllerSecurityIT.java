package org.synyx.urlaubsverwaltung.person.web;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.context.WebApplicationContext;
import org.synyx.urlaubsverwaltung.SingleTenantTestContainersBase;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.person.Role;

import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;
import static org.synyx.urlaubsverwaltung.person.Role.USER;

@SpringBootTest
class PersonsExternalViewControllerSecurityIT extends SingleTenantTestContainersBase {

    @Autowired
    private WebApplicationContext context;

    @MockitoBean
    private PersonService personService;

    @ParameterizedTest
    @ValueSource(strings = {"OFFICE", "BOSS"})
    void showsExternalPersonsToOfficeAndBoss(String role) throws Exception {

        final Person signedInUser = new Person("signedIn", "Muster", "Marlene", "marlene@example.org");
        signedInUser.setId(1L);
        signedInUser.setPermissions(List.of(USER, Role.valueOf(role)));
        when(personService.getSignedInUser()).thenReturn(signedInUser);

        final Person external = new Person("erika", "Extern", "Erika", "erika@example.org");
        external.setId(2L);
        external.setExternal(true);
        external.setPermissions(List.of());
        when(personService.getExternalPersons(any(), anyString())).thenReturn(new PageImpl<>(List.of(external)));

        perform(get("/web/person/external")
            .with(oidcLogin().authorities(new SimpleGrantedAuthority("USER"), new SimpleGrantedAuthority(role))))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("Erika Extern")))
            .andExpect(content().string(containsString("erika@example.org")))
            .andExpect(content().string(containsString("no access")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"USER", "DEPARTMENT_HEAD", "SECOND_STAGE_AUTHORITY", "APPLICATION_REPORT_VIEW"})
    void forbidsExternalPersonsToOthers(String role) throws Exception {

        final Person signedInUser = new Person("signedIn", "Muster", "Marlene", "marlene@example.org");
        signedInUser.setId(1L);
        signedInUser.setPermissions(List.of(USER, Role.valueOf(role)));
        when(personService.getSignedInUser()).thenReturn(signedInUser);

        perform(get("/web/person/external")
            .with(oidcLogin().authorities(new SimpleGrantedAuthority("USER"), new SimpleGrantedAuthority(role))))
            .andExpect(status().isForbidden());
    }

    private ResultActions perform(MockHttpServletRequestBuilder builder) throws Exception {
        return webAppContextSetup(context).apply(springSecurity()).build().perform(builder);
    }
}
