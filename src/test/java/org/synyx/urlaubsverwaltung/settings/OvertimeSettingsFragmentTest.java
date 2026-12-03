package org.synyx.urlaubsverwaltung.settings;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.StaticWebApplicationContext;
import org.springframework.web.servlet.support.RequestContext;
import org.synyx.urlaubsverwaltung.overtime.OvertimeSettings;
import org.thymeleaf.context.WebContext;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.context.webmvc.SpringWebMvcThymeleafRequestContext;
import org.thymeleaf.spring6.naming.SpringContextVariableNames;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.templateresolver.StringTemplateResolver;
import org.thymeleaf.web.servlet.JakartaServletWebApplication;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Renders the overtime settings, whose fields hidden by the overtime transfer must still be posted with their values.
 */
class OvertimeSettingsFragmentTest {

    private static final String USAGE =
        "<form th:object=\"${settings}\"><div th:replace=\"~{settings/overtime/overtime::section}\"></div></form>";

    private static SpringTemplateEngine templateEngine;

    @BeforeAll
    static void setUpTemplateEngine() {

        final StringTemplateResolver inlineResolver = new StringTemplateResolver();
        inlineResolver.setTemplateMode(TemplateMode.HTML);
        inlineResolver.setResolvablePatterns(Set.of("<*"));
        inlineResolver.setOrder(1);

        final ClassLoaderTemplateResolver templateResolver = new ClassLoaderTemplateResolver();
        templateResolver.setPrefix("templates/");
        templateResolver.setSuffix(".html");
        templateResolver.setTemplateMode(TemplateMode.HTML);
        templateResolver.setCharacterEncoding("UTF-8");
        templateResolver.setOrder(2);

        final ResourceBundleMessageSource messageSource = new ResourceBundleMessageSource();
        messageSource.setBasename("messages");
        messageSource.setDefaultEncoding("UTF-8");
        messageSource.setFallbackToSystemLocale(false);

        templateEngine = new SpringTemplateEngine();
        templateEngine.addTemplateResolver(inlineResolver);
        templateEngine.addTemplateResolver(templateResolver);
        templateEngine.setTemplateEngineMessageSource(messageSource);
    }

    @Test
    void ensureSettingsHiddenByTheOvertimeTransferArePostedWithTheirValues() {

        final OvertimeSettings overtimeSettings = new OvertimeSettings();
        overtimeSettings.setOvertimeSyncActive(true);
        overtimeSettings.setOvertimeWritePrivilegedOnly(true);
        overtimeSettings.setOvertimeReductionWithoutApplicationActive(false);
        overtimeSettings.setMaximumOvertime(50);
        overtimeSettings.setMinimumOvertime(20);

        assertThat(render(overtimeSettings)).contains(
            "<input type=\"hidden\" id=\"overtimeSettings.overtimeWritePrivilegedOnly\" name=\"overtimeSettings.overtimeWritePrivilegedOnly\" value=\"true\"",
            "<input type=\"hidden\" id=\"overtimeSettings.overtimeReductionWithoutApplicationActive\" name=\"overtimeSettings.overtimeReductionWithoutApplicationActive\" value=\"false\"",
            "<input type=\"hidden\" id=\"overtimeSettings.maximumOvertime\" name=\"overtimeSettings.maximumOvertime\" value=\"50\"",
            "<input type=\"hidden\" id=\"overtimeSettings.minimumOvertime\" name=\"overtimeSettings.minimumOvertime\" value=\"20\""
        );
    }

    @Test
    void ensureNoHiddenSettingsWithoutTheOvertimeTransfer() {

        final OvertimeSettings overtimeSettings = new OvertimeSettings();
        overtimeSettings.setOvertimeSyncActive(false);

        assertThat(render(overtimeSettings))
            .doesNotContain("type=\"hidden\"")
            .contains("name=\"overtimeSettings.maximumOvertime\"", "name=\"overtimeSettings.minimumOvertime\"");
    }

    private static String render(OvertimeSettings overtimeSettings) {

        final SettingsOvertimeDto settings = new SettingsOvertimeDto();
        settings.setOvertimeSettings(overtimeSettings);
        final Map<String, Object> model = Map.of(
            "settings", settings,
            "overtimeSyncActive", overtimeSettings.isOvertimeSyncActive()
        );

        final MockServletContext servletContext = new MockServletContext();
        final StaticWebApplicationContext applicationContext = new StaticWebApplicationContext();
        applicationContext.setServletContext(servletContext);
        applicationContext.refresh();
        servletContext.setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, applicationContext);

        final MockHttpServletRequest request = new MockHttpServletRequest(servletContext);
        final MockHttpServletResponse response = new MockHttpServletResponse();

        final WebContext context = new WebContext(
            JakartaServletWebApplication.buildApplication(servletContext).buildExchange(request, response),
            Locale.GERMAN,
            model
        );
        final RequestContext requestContext = new RequestContext(request, response, servletContext, model);
        context.setVariable(SpringContextVariableNames.SPRING_REQUEST_CONTEXT, requestContext);
        context.setVariable(SpringContextVariableNames.THYMELEAF_REQUEST_CONTEXT, new SpringWebMvcThymeleafRequestContext(requestContext, request));

        return templateEngine.process(USAGE, context);
    }
}
