package org.synyx.urlaubsverwaltung.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.ModelAndView;
import org.synyx.urlaubsverwaltung.overtime.OvertimePermissionEvaluator;
import org.synyx.urlaubsverwaltung.overtime.OvertimeSettings;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonService;
import org.synyx.urlaubsverwaltung.settings.Settings;
import org.synyx.urlaubsverwaltung.settings.SettingsService;
import org.synyx.urlaubsverwaltung.sicknote.settings.SickNoteSettings;
import org.synyx.urlaubsverwaltung.sicknote.sicknote.SickNotePermissionEvaluator;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import static org.synyx.urlaubsverwaltung.application.me.ApplicationsViewController.MY_APPLICATIONS_ANONYMOUS_PATH;
import static org.synyx.urlaubsverwaltung.person.Role.APPLICATION_REPORT_VIEW;
import static org.synyx.urlaubsverwaltung.person.Role.BOSS;
import static org.synyx.urlaubsverwaltung.person.Role.DEPARTMENT_HEAD;
import static org.synyx.urlaubsverwaltung.person.Role.OFFICE;
import static org.synyx.urlaubsverwaltung.person.Role.SECOND_STAGE_AUTHORITY;
import static org.synyx.urlaubsverwaltung.person.Role.SICK_NOTE_REPORT_VIEW;
import static org.synyx.urlaubsverwaltung.sicknote.me.SickNotesViewController.MY_SICKNOTES_ANONYMOUS_PATH;

/**
 * Interceptor to add menu specific information to all requests
 */
@Component
public class FrameDataProvider implements DataProviderInterface {

    private final PersonService personService;
    private final SettingsService settingsService;
    private final SickNotePermissionEvaluator sickNotePermissionEvaluator;
    private final OvertimePermissionEvaluator overtimePermissionEvaluator;
    private final MenuProperties menuProperties;
    private final String applicationVersion;

    @Autowired
    public FrameDataProvider(
        PersonService personService,
        SettingsService settingsService,
        SickNotePermissionEvaluator sickNotePermissionEvaluator,
        OvertimePermissionEvaluator overtimePermissionEvaluator,
        MenuProperties menuProperties,
        @Value("${info.app.version}") String applicationVersion
    ) {
        this.personService = personService;
        this.settingsService = settingsService;
        this.sickNotePermissionEvaluator = sickNotePermissionEvaluator;
        this.overtimePermissionEvaluator = overtimePermissionEvaluator;
        this.menuProperties = menuProperties;
        this.applicationVersion = applicationVersion;
    }

    @Override
    public void postHandle(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response, @NonNull Object handler, ModelAndView modelAndView) {

        if (addDataIf(modelAndView)) {

            final Person signedInUserInModel = (Person) modelAndView.getModelMap().get("signedInUser");
            final Person user = Objects.requireNonNullElseGet(signedInUserInModel, personService::getSignedInUser);
            final String gravatarUrl = user.getGravatarURL();

            modelAndView.addObject("version", applicationVersion);
            modelAndView.addObject("header_referer", request.getHeader("Referer"));

            modelAndView.addObject("userFirstName", user.getFirstName());
            modelAndView.addObject("userInitials", user.getInitials());
            modelAndView.addObject("userLastName", user.getLastName());
            modelAndView.addObject("userId", user.getId());
            modelAndView.addObject("userExternal", user.isExternal());
            modelAndView.addObject("menuGravatarUrl", gravatarUrl);
            modelAndView.addObject("menuHelpUrl", menuProperties.getHelp().getUrl());

            final Settings settings = settingsService.getSettings();
            modelAndView.addObject("navigation", createNavigation(request, settings, user));
            modelAndView.addObject("gravatarEnabled", settings.getAvatarSettings().isGravatarEnabled());
        }
    }

    private NavigationDto createNavigation(HttpServletRequest request, Settings settings, Person user) {

        final List<NavigationItemDto> companyItems = navCompanyGroup(request, user);
        final List<NavigationItemDto> settingItems = navSettingsGroup(request, settings, user);

        // an external person takes no part in absence management and has nothing of its own
        if (user.isExternal()) {
            return new NavigationDto(List.of(), List.of(), companyItems, settingItems);
        }

        final List<NavigationItemDto> favoriteItems = navFavoritesGroup(request, settings, user);
        final List<NavigationItemDto> basicItems = navBasicGroup(request, settings, user);

        return new NavigationDto(favoriteItems, basicItems, companyItems, settingItems);
    }

    private List<NavigationItemDto> navFavoritesGroup(HttpServletRequest request, Settings settings, Person user) {
        final List<NavigationItemDto> elements = new ArrayList<>();

        final String url = request.getRequestURI();

        final SickNoteSettings sickNoteSettings = settings.getSickNoteSettings();

        final String application = "/web/application/new";
        elements.add(new NavigationItemDto("create-application-link", application, "nav.quick.absence", "", url.equals(application), "create-application-link"));

        if (isAllowedToAddOrSubmitSickNote(user, sickNoteSettings)) {
            final String sickNote = "/web/sicknote/new";
            elements.add(new NavigationItemDto("create-sicknote-link", sickNote, "nav.quick.sicknote", "", url.equals(sickNote), "create-sicknote-link"));
        }

        if (overtimePermissionEvaluator.isAllowedToCreateOvertimeForAnyPerson(user)) {
            final String overtime = "/web/overtime/new";
            elements.add(new NavigationItemDto("create-overtime-link", overtime, "nav.quick.overtime", "", url.equals(overtime), "create-overtime-link"));
        }

        return elements;
    }

    private List<NavigationItemDto> navBasicGroup(HttpServletRequest request, Settings settings, Person user) {
        final List<NavigationItemDto> elements = new ArrayList<>();

        final String url = request.getRequestURI();

        final String overview = "/web/person/%d/overview".formatted(user.getId());
        final String application = "/web/application";
        final String absenceOverview = "/web/absences";
        final String myApplications = MY_APPLICATIONS_ANONYMOUS_PATH;
        final String myApplicationsStatistics = "/web/persons/me/applications/statistics";
        final String mySicknotes = MY_SICKNOTES_ANONYMOUS_PATH;
        final String overtime = "/web/overtime";

        elements.add(new NavigationItemDto("basic-overview-link", overview, "nav.basic.overview", "house", url.equals(overview)));
        elements.add(new NavigationItemDto("basic-application-link", application, "nav.basic.absence-todos", "list-todo", url.equals(application)));
        elements.add(new NavigationItemDto("basic-absence-overview-link", absenceOverview, "nav.basic.absence-overview", "calendar-range", url.equals(absenceOverview)));

        final boolean myApplicationsActive = url.equals(myApplications) || url.matches("/web/persons/\\d+/applications$");
        final boolean myApplicationsStatisticsActive = url.equals(myApplicationsStatistics);
        final boolean myApplicationsRootActive = myApplicationsActive || myApplicationsStatisticsActive;

        final NavigationItemDto applicationsRootLink = new NavigationItemDto("basic-absence-link", myApplications, "nav.basic.my-absences", "sun", myApplicationsRootActive);
        elements.add(applicationsRootLink.withSubItems(List.of(
            new NavigationItemDto("basic-absence-overview-link", myApplications, "nav.basic.my-absences.overview", "", myApplicationsActive),
            new NavigationItemDto("basic-absence-statistics-link", myApplicationsStatistics, "nav.basic.my-absences.statistics", "", myApplicationsStatisticsActive)
        )));

        elements.add(new NavigationItemDto("basic-sicknote-link", mySicknotes, "nav.basic.my-sicknotes", "briefcase-medical", url.equals(mySicknotes) || url.matches("/web/persons/\\d+/sicknotes$")));

        if (overtimeEnabled(settings.getOvertimeSettings())) {
            elements.add(new NavigationItemDto("basic-overtime-link", overtime, "nav.basic.my-overtimes", "clock-arrow-up", url.equals(overtime)));
        }

        return elements;
    }

    private List<NavigationItemDto> navCompanyGroup(HttpServletRequest request, Person user) {
        final List<NavigationItemDto> elements = new ArrayList<>();

        final String url = request.getRequestURI();

        final boolean canViewOverview = user.hasAnyRole(OFFICE, BOSS);
        if (canViewOverview) {
            final String overview = "/web/company/overview";
            elements.add(new NavigationItemDto("company-overview-link", overview, "nav.company.overview", "activity", url.equals(overview)));
        }

        final boolean canViewPersons = user.hasRole(OFFICE) || user.hasRole(BOSS) || user.hasRole(DEPARTMENT_HEAD) || user.hasRole(SECOND_STAGE_AUTHORITY);
        if (canViewPersons) {
            final String person = "/web/person";
            elements.add(new NavigationItemDto("company-person-link", person, "nav.company.staff", "user", url.equals(person), "navigation-persons-link"));
        }

        final boolean canViewDepartments = user.hasRole(OFFICE) || user.hasRole(BOSS);
        if (canViewDepartments) {
            final String department = "/web/department";
            elements.add(new NavigationItemDto("company-department-link", department, "nav.company.departments", "users", url.equals(department)));
        }

        final boolean canViewBlackoutPeriods = user.hasRole(OFFICE) || user.hasRole(BOSS);
        if (canViewBlackoutPeriods) {
            final String blackoutPeriod = "/web/blackoutperiod";
            elements.add(new NavigationItemDto("company-blackoutperiod-link", blackoutPeriod, "nav.company.blackoutperiods", "lock", url.equals(blackoutPeriod)));
        }

        final boolean canViewCompanyClosures = user.hasRole(OFFICE) || user.hasRole(BOSS);
        if (canViewCompanyClosures) {
            final String companyClosure = "/web/company-closure";
            // the list as well as the new and edit forms of a closure day, e.g. /web/company-closure/12-24/edit
            final boolean companyClosureActive = url.equals(companyClosure) || url.startsWith(companyClosure + "/");
            elements.add(new NavigationItemDto("company-companyclosure-link", companyClosure, "nav.company.company-closures", "calendar", companyClosureActive));
        }

        final boolean canViewApplications = user.hasAnyRole(OFFICE, BOSS, DEPARTMENT_HEAD, SECOND_STAGE_AUTHORITY, APPLICATION_REPORT_VIEW);
        if (canViewApplications) {

            final String overview = "/web/application/statistics";
            final String statistics = "/web/absence/statistics";

            final boolean overviewActive = url.equals(overview);
            final boolean statisticsActive = url.equals(statistics);
            final boolean rootActive = overviewActive || statisticsActive;

            final NavigationItemDto rootItem =
                new NavigationItemDto("company-application-link", overview, "nav.company.applications", "sun", rootActive, "navigation-applications-link");

            elements.add(rootItem.withSubItems(List.of(
                new NavigationItemDto("company-application-overview-link", overview, "nav.company.applications.overview", "", overviewActive),
                new NavigationItemDto("company-application-statistics-link", statistics, "nav.company.applications.statistics", "", statisticsActive, "navigation-applications-statistics-link")
            )));
        }

        final boolean canViewSickNotes = user.hasRole(SICK_NOTE_REPORT_VIEW) || sickNotePermissionEvaluator.isAllowedToViewSickNotesOfOtherPersons(user);
        if (canViewSickNotes) {

            final String sickdays = "/web/sickdays";
            final String statistics = "/web/sicknote/statistics";

            final boolean sickdaysActive = url.equals(sickdays);
            final boolean statisticsActive = url.equals(statistics);
            final boolean rootActive = sickdaysActive || statisticsActive;

            final NavigationItemDto rootItem =
                new NavigationItemDto("company-sicknote-link", sickdays, "nav.company.sicknotes", "briefcase-medical", rootActive, "navigation-sick-notes-link");

            elements.add(rootItem.withSubItems(List.of(
                new NavigationItemDto("company-sicknote-overview-link", sickdays, "nav.company.sicknotes.overview", "", sickdaysActive),
                new NavigationItemDto("company-sicknote-statistics-link", statistics, "nav.company.sicknotes.statistics", "", statisticsActive, "navigation-sick-notes-statistics-link")
            )));
        }

        final boolean canViewOvertimes = overtimePermissionEvaluator.isAllowedToViewOvertimeOfOtherPersons(user);
        if (canViewOvertimes) {
            final String overtimeStatistics = "/web/overtime/statistics";
            elements.add(new NavigationItemDto("company-overtime-link", overtimeStatistics, "nav.company.overtimes", "clock-arrow-up", url.equals(overtimeStatistics)));
        }

        return elements;
    }

    private List<NavigationItemDto> navSettingsGroup(HttpServletRequest request, Settings settings, Person user) {
        final List<NavigationItemDto> elements = new ArrayList<>();

        final boolean canViewSettings = user.hasRole(OFFICE);
        if (canViewSettings) {

            final String url = request.getRequestURI();

            final String absences = "/web/settings/absences";
            final String absenceTypes = "/web/settings/absence-types";
            final String overtime = "/web/settings/overtime";
            final String publicHolidays = "/web/settings/public-holidays";
            final String account = "/web/settings/account";
            final String avatar = "/web/settings/avatar";
            final String calendar = "/web/settings/calendar";
            final String calendarSync = "/web/settings/calendar-sync";

            elements.add(new NavigationItemDto("settings-absence-link", absences, "nav.settings.absence", "calendar-cog", url.equals(absences), "settings-absence-link"));
            elements.add(new NavigationItemDto("settings-absencetypes-link", absenceTypes, "nav.settings.absenceTypes", "calendar-cog", url.equals(absenceTypes), "settings-absencetypes-link"));
            elements.add(new NavigationItemDto("settings-overtime-link", overtime, "nav.settings.overtime", "clock-cog", url.equals(overtime), "settings-overtime-link"));
            elements.add(new NavigationItemDto("settings-public-holiday-link", publicHolidays, "nav.settings.publicHolidays", "calendar-cog", url.equals(publicHolidays), "settings-public-holiday-link"));
            elements.add(new NavigationItemDto("settings-holiday-account-link", account, "nav.settings.account", "user-cog", url.equals(account), "settings-holiday-account-link"));
            elements.add(new NavigationItemDto("settings-avatar-link", avatar, "nav.settings.avatar", "user-cog", url.equals(avatar), "settings-avatar-link"));
            elements.add(new NavigationItemDto("settings-calendar-link", calendar, "nav.settings.calendar", "calendar-cog", url.equals(calendar), "settings-calendar-link"));
            elements.add(new NavigationItemDto("settings-calendar-sync-link", calendarSync, "nav.settings.calendarSync", "calendar-cog", url.equals(calendarSync), "settings-calendar-sync-link"));
        }

        return elements;
    }

    private boolean overtimeEnabled(OvertimeSettings overtimeSettings) {
        return overtimeSettings.isOvertimeActive();
    }

    private boolean isAllowedToAddOrSubmitSickNote(Person user, SickNoteSettings sickNoteSettings) {
        var userIsAllowedToSubmitSickNotes = sickNoteSettings.getUserIsAllowedToSubmitSickNotes();
        return sickNotePermissionEvaluator.isAllowedToAddSickNotesForOtherPersons(user) || userIsAllowedToSubmitSickNotes;
    }
}
