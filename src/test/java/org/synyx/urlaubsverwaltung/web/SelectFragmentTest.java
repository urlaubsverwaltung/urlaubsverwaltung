package org.synyx.urlaubsverwaltung.web;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templatemode.TemplateMode;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;
import org.thymeleaf.templateresolver.StringTemplateResolver;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Renders the select fragment, which links a select with errors to its error message.
 */
class SelectFragmentTest {

    private static final String OPTIONS = "<option th:fragment=\"options\" value=\"1\">eins</option>";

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

        templateEngine = new SpringTemplateEngine();
        templateEngine.addTemplateResolver(inlineResolver);
        templateEngine.addTemplateResolver(templateResolver);
    }

    @Test
    void ensureSelectWithErrorsIsInvalidAndDescribedByTheError() {

        final String html = render("ariaInvalid=true, ariaDescribedBy='number-error'");

        assertThat(html).contains("aria-invalid=\"true\"", "aria-describedby=\"number-error\"");
    }

    @Test
    void ensureSelectWithoutErrorsHasNoAriaAttributes() {

        final String html = render("ariaInvalid=false");

        assertThat(html).doesNotContain("aria-invalid", "aria-describedby");
    }

    @Test
    void ensureSelectOfOtherUsagesHasNoAriaAttributes() {

        final String html = render(null);

        assertThat(html).doesNotContain("aria-invalid", "aria-describedby");
    }

    private static String render(String ariaParameters) {
        final String parameters = ariaParameters == null ? "" : ", " + ariaParameters;
        final String usage = "<div>" + OPTIONS + "<span th:replace=\"~{fragments/select::one(id='number', name='number', options=~{::options}" + parameters + ")}\"></span></div>";
        final String html = templateEngine.process(usage, new Context());
        return html.substring(html.indexOf("<select"), html.indexOf(">", html.indexOf("<select")) + 1);
    }
}
