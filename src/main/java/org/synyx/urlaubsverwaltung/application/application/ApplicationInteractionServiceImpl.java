package org.synyx.urlaubsverwaltung.application.application;

import org.slf4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.synyx.urlaubsverwaltung.account.AccountInteractionService;
import org.synyx.urlaubsverwaltung.application.comment.ApplicationComment;
import org.synyx.urlaubsverwaltung.application.comment.ApplicationCommentAction;
import org.synyx.urlaubsverwaltung.application.comment.ApplicationCommentService;
import org.synyx.urlaubsverwaltung.department.Department;
import org.synyx.urlaubsverwaltung.department.DepartmentService;
import org.synyx.urlaubsverwaltung.person.Person;
import org.synyx.urlaubsverwaltung.person.PersonDeletedEvent;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static java.lang.String.format;
import static java.lang.invoke.MethodHandles.lookup;
import static org.slf4j.LoggerFactory.getLogger;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.ALLOWED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.ALLOWED_CANCELLATION_REQUESTED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.REJECTED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.TEMPORARY_ALLOWED;
import static org.synyx.urlaubsverwaltung.application.application.ApplicationStatus.WAITING;
import static org.synyx.urlaubsverwaltung.application.comment.ApplicationCommentAction.ALLOWED_DIRECTLY;
import static org.synyx.urlaubsverwaltung.application.comment.ApplicationCommentAction.APPLIED;
import static org.synyx.urlaubsverwaltung.application.comment.ApplicationCommentAction.CANCELLED;
import static org.synyx.urlaubsverwaltung.application.comment.ApplicationCommentAction.CANCELLED_DIRECTLY;
import static org.synyx.urlaubsverwaltung.application.comment.ApplicationCommentAction.CANCEL_REQUESTED;
import static org.synyx.urlaubsverwaltung.application.comment.ApplicationCommentAction.CANCEL_REQUESTED_DECLINED;
import static org.synyx.urlaubsverwaltung.application.comment.ApplicationCommentAction.EDITED;
import static org.synyx.urlaubsverwaltung.application.comment.ApplicationCommentAction.REVOKED;

@Service
@Transactional
class ApplicationInteractionServiceImpl implements ApplicationInteractionService {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    private static final int MIN_DAYS_LEFT_BEFORE_REMINDING_IS_POSSIBLE = 2;

    private final ApplicationService applicationService;
    private final AccountInteractionService accountInteractionService;
    private final ApplicationCommentService commentService;
    private final ApplicationMailService applicationMailService;
    private final DepartmentService departmentService;
    private final ApplicationForLeavePermissionEvaluator permissionEvaluator;
    private final Clock clock;
    private final ApplicationEventPublisher applicationEventPublisher;

    @Autowired
    ApplicationInteractionServiceImpl(
        ApplicationService applicationService,
        ApplicationCommentService commentService,
        AccountInteractionService accountInteractionService,
        ApplicationMailService applicationMailService,
        DepartmentService departmentService, ApplicationForLeavePermissionEvaluator permissionEvaluator, Clock clock,
        ApplicationEventPublisher applicationEventPublisher
    ) {
        this.applicationService = applicationService;
        this.commentService = commentService;
        this.accountInteractionService = accountInteractionService;
        this.applicationMailService = applicationMailService;
        this.departmentService = departmentService;
        this.permissionEvaluator = permissionEvaluator;
        this.clock = clock;
        this.applicationEventPublisher = applicationEventPublisher;
    }

    @Override
    public Application apply(Application application, Person applier, Optional<String> comment) {

        final Person person = application.getPerson();
        final List<Department> departments = departmentService.getAssignedDepartmentsOfMember(person);
        // check if a two stage approval is set for the Department
        departments.stream()
            .filter(Department::isTwoStageApproval)
            .forEach(_ -> application.setTwoStageApproval(true));

        application.setStatus(WAITING);
        application.setApplier(applier);
        application.setApplicationDate(LocalDate.now(clock));

        final Application savedApplication = applicationService.save(application);

        LOG.info("Created application for leave: {}", savedApplication);

        // COMMENT
        final ApplicationComment createdComment = commentService.create(savedApplication, APPLIED, comment, applier);

        // EMAILS
        if (person.equals(applier)) {
            // person himself applies for leave
            // person gets a confirmation email with the data of the application for leave
            applicationMailService.sendAppliedNotificationByApplicant(savedApplication, createdComment);
        } else {
            // The person gets an email that someone else has applied for leave on behalf
            applicationMailService.sendAppliedByManagementNotificationByManagement(savedApplication, createdComment);
        }

        // relevant management person gets email that a new application for leave has been created
        applicationMailService.sendAppliedNotificationToManagement(savedApplication, createdComment);

        // send email to replacement to inform beforehand the confirmation
        for (HolidayReplacementEntity holidayReplacement : savedApplication.getHolidayReplacements()) {
            applicationMailService.notifyHolidayReplacementForApply(holidayReplacement, savedApplication, applier);
        }

        // update remaining vacation days (if there is already a holidays account for next year)
        accountInteractionService.updateRemainingVacationDays(savedApplication.getStartDate().getYear(), person);

        applicationEventPublisher.publishEvent(ApplicationAppliedEvent.of(savedApplication));
        return savedApplication;
    }

    @Override
    public Application allow(Application application, Person privilegedUser, Optional<String> comment) throws NotPrivilegedToApproveException {

        final ApplicationForLeavePermissions permissions = permissionEvaluator.of(privilegedUser, application);

        // a department head of a department with two stage approval allows it for the second stage authority to decide
        if (permissions.isAllowedToAllowTemporarily()) {
            return allowTemporary(application, privilegedUser, comment);
        }

        if (permissions.isAllowedToAllowWaiting() || permissions.isAllowedToAllowTemporaryAllowed()) {
            return allowFinally(application, privilegedUser, comment);
        }

        throw new NotPrivilegedToApproveException(format(
            "User '%s' is not allowed to allow the application for leave with id %d in status %s",
            privilegedUser.getId(), application.getId(), application.getStatus()));
    }

    @Override
    public Application directAllow(Application application, Person applier, Optional<String> comment) {

        application.setStatus(ALLOWED);
        application.setApplier(applier);
        application.setApplicationDate(LocalDate.now(clock));

        final Application savedApplication = applicationService.save(application);
        LOG.info("Created application for leave and allow directly via not required approval: {}", savedApplication);

        // COMMENT
        final ApplicationComment createdComment = commentService.create(savedApplication, ALLOWED_DIRECTLY, comment, applier);

        // EMAILS
        final Person person = application.getPerson();
        if (person.equals(applier)) {
            // person himself applies for leave
            // person gets a confirmation email with the data of the application for leave
            applicationMailService.sendConfirmationAllowedDirectlyByApplicant(savedApplication, createdComment);
        } else {
            // The person gets an email that someone else has applied for leave on behalf
            applicationMailService.sendConfirmationAllowedDirectlyByManagement(savedApplication, createdComment);
        }

        // relevant management person gets email that a new directly allowed application for leave has been created
        applicationMailService.sendDirectlyAllowedNotificationToManagement(savedApplication, createdComment);

        // send email to replacement to inform beforehand the confirmation
        for (HolidayReplacementEntity holidayReplacement : savedApplication.getHolidayReplacements()) {
            applicationMailService.notifyHolidayReplacementAboutDirectlyAllowedApplication(holidayReplacement, savedApplication);
        }

        // update remaining vacation days (if there is already a holidays account for next year
        // TODO - wann brachen wir das? Nur wenn die category HOLIDAY ist?
        accountInteractionService.updateRemainingVacationDays(savedApplication.getStartDate().getYear(), person);

        applicationEventPublisher.publishEvent(ApplicationAllowedEvent.of(savedApplication));
        return savedApplication;
    }


    private Application allowTemporary(Application applicationForLeave, Person privilegedUser, Optional<String> comment) {

        applicationForLeave.setStatus(TEMPORARY_ALLOWED);
        applicationForLeave.setBoss(privilegedUser);
        applicationForLeave.setEditedDate(LocalDate.now(clock));
        final Application savedApplication = applicationService.save(applicationForLeave);

        LOG.info("Temporary allowed application for leave: {}", savedApplication);

        final ApplicationComment createdComment = commentService.create(savedApplication,
            ApplicationCommentAction.TEMPORARY_ALLOWED, comment, privilegedUser);

        applicationMailService.sendTemporaryAllowedNotificationByManagement(savedApplication, createdComment, privilegedUser);

        applicationEventPublisher.publishEvent(ApplicationAllowedTemporarilyEvent.of(savedApplication));
        return savedApplication;
    }

    private Application allowFinally(Application applicationForLeave, Person privilegedUser, Optional<String> comment) {

        applicationForLeave.setStatus(ALLOWED);
        applicationForLeave.setBoss(privilegedUser);
        applicationForLeave.setEditedDate(LocalDate.now(clock));
        final Application savedApplication = applicationService.save(applicationForLeave);

        LOG.info("Allowed application for leave: {}", savedApplication);

        final ApplicationComment createdComment = commentService.create(savedApplication, ApplicationCommentAction.ALLOWED,
            comment, privilegedUser);

        applicationMailService.sendAllowedNotification(savedApplication, createdComment);

        for (HolidayReplacementEntity holidayReplacement : savedApplication.getHolidayReplacements()) {
            applicationMailService.notifyHolidayReplacementAllow(holidayReplacement, savedApplication);
        }

        applicationEventPublisher.publishEvent(ApplicationAllowedEvent.of(savedApplication));
        return savedApplication;
    }


    @Override
    public Application reject(Application application, Person privilegedUser, Optional<String> comment) {

        application.setStatus(REJECTED);
        application.setBoss(privilegedUser);
        application.setEditedDate(LocalDate.now(clock));
        final Application savedApplication = applicationService.save(application);

        LOG.info("Rejected application for leave: {}", savedApplication);

        final ApplicationComment createdComment = commentService.create(savedApplication, ApplicationCommentAction.REJECTED, comment,
            privilegedUser);

        applicationMailService.sendRejectedNotification(savedApplication, createdComment);

        for (HolidayReplacementEntity holidayReplacement : savedApplication.getHolidayReplacements()) {
            applicationMailService.notifyHolidayReplacementAboutCancellation(holidayReplacement, savedApplication, privilegedUser);
        }

        accountInteractionService.updateRemainingVacationDays(savedApplication.getStartDate().getYear(), savedApplication.getPerson());

        applicationEventPublisher.publishEvent(ApplicationRejectedEvent.of(savedApplication));
        return application;
    }


    @Override
    public Application cancel(Application application, Person canceller, Optional<String> comment) {

        final Person person = application.getPerson();

        application.setCanceller(canceller);
        application.setCancelDate(LocalDate.now(clock));

        final boolean revokable = application.hasStatus(WAITING)
            || (application.hasStatus(TEMPORARY_ALLOWED) && !permissionEvaluator.of(canceller, application).isAllowedToCancel());

        if (revokable) {
            // a temporarily allowed application is not finally allowed yet, a cancellation request would turn into a final allowance when declined
            revokeApplication(application, canceller, comment);
        } else if (application.hasStatus(ALLOWED) || application.hasStatus(ALLOWED_CANCELLATION_REQUESTED) || application.hasStatus(TEMPORARY_ALLOWED)) {
            cancelApplication(application, canceller, comment);
        }

        accountInteractionService.updateRemainingVacationDays(application.getStartDate().getYear(), person);

        publishCancelledOfCompanyClosure(application);
        return application;
    }

    @Override
    public Application directCancel(Application application, Person canceller, Optional<String> comment) {

        final boolean colleaguesKnowAboutIt = isKnownToColleagues(application);
        application.setStatus(ApplicationStatus.CANCELLED);
        application.setCanceller(canceller);
        application.setCancelDate(LocalDate.now(clock));

        final Application savedApplication = applicationService.save(application);
        LOG.info("Cancelled application for leave without approval (directly): {}", savedApplication);

        // Comment
        final ApplicationComment createdComment = commentService.create(savedApplication, CANCELLED_DIRECTLY, comment, canceller);

        // E-Mails
        final Person person = application.getPerson();
        if (person.equals(canceller)) {
            // person himself applies for leave
            // person gets a confirmation email with the data of the application for leave
            applicationMailService.sendCancelledDirectlyConfirmationByApplicant(savedApplication, createdComment);
        } else {
            // The person gets an email that someone else has cancelled an application on behalf
            applicationMailService.sendCancelledDirectlyConfirmationByManagement(savedApplication, createdComment);
        }

        applicationMailService.sendCancelledDirectlyToManagement(savedApplication, createdComment);
        if (colleaguesKnowAboutIt) {
            applicationMailService.sendCancelledToColleagues(savedApplication);
        }

        for (HolidayReplacementEntity holidayReplacement : savedApplication.getHolidayReplacements()) {
            applicationMailService.notifyHolidayReplacementAboutCancellation(holidayReplacement, savedApplication, canceller);
        }

        // update remaining vacation days (if there is already a holidays account for next year
        // TODO - wann brachen wir das? Nur wenn die category HOLIDAY ist?
        accountInteractionService.updateRemainingVacationDays(savedApplication.getStartDate().getYear(), person);

        applicationEventPublisher.publishEvent(ApplicationCancelledEvent.of(savedApplication));
        publishCancelledOfCompanyClosure(savedApplication);
        return savedApplication;
    }

    @Override
    public Application allowForCompanyClosure(Application application, Person applier, String comment) {

        application.setStatus(ALLOWED);
        application.setApplier(applier);
        application.setBoss(applier);
        application.setApplicationDate(LocalDate.now(clock));

        final Application savedApplication = applicationService.save(application);
        LOG.info("Allowed application for leave of a company closure: {}", savedApplication);

        commentService.create(savedApplication, ALLOWED_DIRECTLY, Optional.of(comment), applier);
        accountInteractionService.updateRemainingVacationDays(savedApplication.getStartDate().getYear(), savedApplication.getPerson());

        applicationEventPublisher.publishEvent(ApplicationAllowedEvent.of(savedApplication));
        return savedApplication;
    }

    @Override
    public Application cancelForCompanyClosure(Application application, Person canceller, String comment) {

        application.setStatus(ApplicationStatus.CANCELLED);
        application.setCanceller(canceller);
        application.setCancelDate(LocalDate.now(clock));

        final Application savedApplication = applicationService.save(application);
        LOG.info("Cancelled application for leave of a company closure: {}", savedApplication);

        commentService.create(savedApplication, CANCELLED, Optional.of(comment), canceller);
        accountInteractionService.updateRemainingVacationDays(savedApplication.getStartDate().getYear(), savedApplication.getPerson());

        applicationEventPublisher.publishEvent(ApplicationCancelledEvent.of(savedApplication));
        return savedApplication;
    }

    private void publishCancelledOfCompanyClosure(Application application) {
        if (application.getCompanyClosureId() != null) {
            applicationEventPublisher.publishEvent(new ApplicationOfCompanyClosureCancelledEvent(application));
        }
    }

    private void revokeApplication(Application application, Person canceller, Optional<String> comment) {

        application.setStatus(ApplicationStatus.REVOKED);
        final Application savedApplication = applicationService.save(application);
        LOG.info("Revoked application for leave: {}", savedApplication);

        final ApplicationComment savedComment = commentService.create(savedApplication, REVOKED, comment, canceller);
        applicationMailService.sendRevokedNotifications(application, savedComment);

        for (HolidayReplacementEntity holidayReplacement : savedApplication.getHolidayReplacements()) {
            applicationMailService.notifyHolidayReplacementAboutCancellation(holidayReplacement, savedApplication, canceller);
        }
        applicationEventPublisher.publishEvent(ApplicationRevokedEvent.of(savedApplication));
    }


    private void cancelApplication(Application application, Person canceller, Optional<String> comment) {

        if (permissionEvaluator.of(canceller, application).isAllowedToCancel()) {
            /*
             * Only management with the role application_cancel can cancel allowed applications for leave directly,
             * users have to request cancellation
             */
            final boolean colleaguesKnowAboutIt = isKnownToColleagues(application);
            application.setStatus(ApplicationStatus.CANCELLED);
            final Application savedApplication = applicationService.save(application);

            LOG.info("Cancelled application for leave: {}", savedApplication);

            final ApplicationComment savedComment = commentService.create(savedApplication, CANCELLED, comment, canceller);
            applicationMailService.sendCancelledConfirmationByManagement(savedApplication, savedComment);
            if (colleaguesKnowAboutIt) {
                applicationMailService.sendCancelledToColleagues(savedApplication);
            }

            for (HolidayReplacementEntity holidayReplacement : savedApplication.getHolidayReplacements()) {
                applicationMailService.notifyHolidayReplacementAboutCancellation(holidayReplacement, savedApplication, canceller);
            }
            applicationEventPublisher.publishEvent(ApplicationCancelledEvent.of(savedApplication));
        } else {
            /*
             * Users cannot cancel already allowed applications directly.
             * Their comment status will be CANCEL_REQUESTED
             * and the application status will be ALLOWED_CANCELLATION_REQUESTED until
             * someone approves the request.
             */
            application.setStatus(ALLOWED_CANCELLATION_REQUESTED);
            final Application savedApplication = applicationService.save(application);

            LOG.info("Request cancellation of application for leave: {}", savedApplication);

            final ApplicationComment createdComment = commentService.create(savedApplication, CANCEL_REQUESTED, comment, canceller);
            applicationMailService.sendCancellationRequest(savedApplication, createdComment);
            applicationEventPublisher.publishEvent(ApplicationCancellationRequestedEvent.of(savedApplication));
        }
    }

    /**
     * Colleagues are told about an application only once it is allowed, so they must not learn about the
     * cancellation of one that never was. The application of a company closure is allowed without telling them.
     */
    private static boolean isKnownToColleagues(Application application) {
        return application.getCompanyClosureId() == null
            && (application.hasStatus(ALLOWED) || application.hasStatus(ALLOWED_CANCELLATION_REQUESTED));
    }

    @Override
    public Application declineCancellationRequest(Application applicationForLeave, Person canceller, Optional<String> comment) {

        if (applicationForLeave.getStatus().compareTo(ALLOWED_CANCELLATION_REQUESTED) != 0) {
            throw new DeclineCancellationRequestedApplicationForLeaveNotAllowedException(format("Cannot cancel the cancellation " +
                "request of the application for leave with id %d because the status is %s and not " +
                "allowed_cancellation_requested.", applicationForLeave.getId(), applicationForLeave.getStatus()));
        }

        applicationForLeave.setStatus(ALLOWED);
        applicationForLeave.setEditedDate(LocalDate.now(clock));
        final Application savedApplication = applicationService.save(applicationForLeave);

        final ApplicationComment applicationComment = commentService.create(savedApplication, CANCEL_REQUESTED_DECLINED, comment, canceller);

        applicationMailService.sendDeclinedCancellationRequestApplicationNotification(savedApplication, applicationComment, canceller);

        applicationEventPublisher.publishEvent(ApplicationDeclinedCancellationRequestEvent.of(savedApplication));
        return savedApplication;
    }

    @Override
    public Application createFromConvertedSickNote(Application application, Person creator) {

        // create an application for leave that is allowed directly
        application.setApplier(creator);
        application.setStatus(ALLOWED);

        final Application savedApplication = applicationService.save(application);

        commentService.create(savedApplication, ApplicationCommentAction.CONVERTED, Optional.empty(), creator);
        applicationMailService.sendSickNoteConvertedToVacationNotification(savedApplication);

        accountInteractionService.updateRemainingVacationDays(savedApplication.getStartDate().getYear(), savedApplication.getPerson());

        applicationEventPublisher.publishEvent(ApplicationCreatedFromSickNoteEvent.of(savedApplication));
        return savedApplication;
    }

    @Override
    public Application remind(Application application) throws RemindAlreadySentException, ImpatientAboutApplicationForLeaveProcessException {

        final LocalDate remindDate = application.getRemindDate();
        if (remindDate == null) {
            final LocalDate minDateForNotification = application.getApplicationDate().plusDays(MIN_DAYS_LEFT_BEFORE_REMINDING_IS_POSSIBLE);

            if (minDateForNotification.isAfter(LocalDate.now(clock))) {
                throw new ImpatientAboutApplicationForLeaveProcessException("It's too early to remind the bosses!");
            }
        }

        if (remindDate != null && remindDate.isEqual(LocalDate.now(clock))) {
            throw new RemindAlreadySentException("Reminding is possible maximum one time per day!");
        }

        applicationMailService.sendRemindNotificationToManagement(application);

        application.setRemindDate(LocalDate.now(clock));
        return applicationService.save(application);
    }

    @Override
    public Application refer(Application application, Person recipient, Person sender) {

        commentService.create(application, ApplicationCommentAction.REFERRED, Optional.of(recipient.getNiceName()), sender);
        applicationMailService.sendReferredToManagementNotification(application, recipient, sender);

        return application;
    }

    @Override
    public Optional<Application> get(Long applicationId) {
        return applicationService.getApplicationById(applicationId);
    }

    @Override
    public Application edit(Application oldApplication, Application editedApplication, Person editor, Optional<String> comment) {

        if (!permissionEvaluator.of(editor, oldApplication).isAllowedToEdit()) {
            throw new EditApplicationForLeaveNotAllowedException(format("Cannot edit application for leave " +
                "with id %d because editor %s has not enough permissions", oldApplication.getId(), editor.getId()));
        }

        if (!oldApplication.getPerson().equals(editedApplication.getPerson())) {
            throw new EditApplicationForLeaveNotAllowedException("Cannot change person of exiting application during edit.");
        }

        if (!oldApplication.getStartDate().equals(editedApplication.getStartDate())) {
            // the reminders announce the start date, the moved application has to be reminded again
            editedApplication.setUpcomingApplicationsReminderSend(null);
            editedApplication.setUpcomingHolidayReplacementNotificationSend(null);
        }

        editedApplication.setEditedDate(LocalDate.now(clock));
        final Application savedEditedApplication = applicationService.save(editedApplication);

        commentService.create(savedEditedApplication, EDITED, comment, editor);

        applicationMailService.sendEditedNotification(savedEditedApplication, editor);

        final List<HolidayReplacementEntity> addedReplacements = replacementAdded(oldApplication, savedEditedApplication);
        final List<HolidayReplacementEntity> deletedReplacements = replacementDeleted(oldApplication, savedEditedApplication);

        final boolean relevantEntriesChanged = relevantEntriesChanged(oldApplication, savedEditedApplication);
        for (final HolidayReplacementEntity replacement : savedEditedApplication.getHolidayReplacements()) {
            replacementOf(replacement.getPerson(), oldApplication.getHolidayReplacements())
                .filter(oldReplacement -> relevantEntriesChanged || !Objects.toString(oldReplacement.getNote(), "").equals(Objects.toString(replacement.getNote(), "")))
                .ifPresent(_ -> applicationMailService.notifyHolidayReplacementAboutEdit(replacement, savedEditedApplication, editor));
        }

        // an allowed application is not allowed again, so its new replacements get the confirmation right away
        final boolean allowed = savedEditedApplication.hasStatus(ALLOWED) || savedEditedApplication.hasStatus(ALLOWED_CANCELLATION_REQUESTED);
        for (final HolidayReplacementEntity replacement : addedReplacements) {
            if (allowed) {
                applicationMailService.notifyHolidayReplacementAllow(replacement, savedEditedApplication);
            } else {
                applicationMailService.notifyHolidayReplacementForApply(replacement, savedEditedApplication, editor);
            }
        }

        for (final HolidayReplacementEntity replacement : deletedReplacements) {
            applicationMailService.notifyHolidayReplacementAboutCancellation(replacement, savedEditedApplication, editor);
        }

        // the edit may move the application into another year, update from the earlier one
        final int firstChangedYear = Math.min(oldApplication.getStartDate().getYear(), savedEditedApplication.getStartDate().getYear());
        accountInteractionService.updateRemainingVacationDays(firstChangedYear, savedEditedApplication.getPerson());

        applicationEventPublisher.publishEvent(ApplicationUpdatedEvent.of(savedEditedApplication, editor));
        return savedEditedApplication;
    }

    /**
     * Deletes all {@link Application} and {@link org.synyx.urlaubsverwaltung.application.comment.ApplicationComment}
     * in the database of applicant with person.
     *
     * @param event the person which is deleted and whose applications should be deleted
     */
    @EventListener
    void deleteAllByPerson(PersonDeletedEvent event) {
        final Person personToBeDeleted = event.person();
        commentService.deleteByApplicationPerson(personToBeDeleted);
        commentService.deleteCommentAuthor(personToBeDeleted);

        final List<Application> deletedApplications = applicationService.deleteApplicationsByPerson(personToBeDeleted);

        applicationService.deleteInteractionWithApplications(personToBeDeleted);

        deletedApplications.stream()
            .map(ApplicationDeletedEvent::of)
            .forEach(applicationEventPublisher::publishEvent);
    }

    // by person: the equality of a replacement includes its note, a changed note is no other replacement
    private List<HolidayReplacementEntity> replacementAdded(Application oldApplication, Application savedEditedApplication) {
        return savedEditedApplication.getHolidayReplacements()
            .stream()
            .filter(replacement -> replacementOf(replacement.getPerson(), oldApplication.getHolidayReplacements()).isEmpty())
            .toList();
    }

    private List<HolidayReplacementEntity> replacementDeleted(Application oldApplication, Application savedEditedApplication) {
        return oldApplication.getHolidayReplacements()
            .stream()
            .filter(replacement -> replacementOf(replacement.getPerson(), savedEditedApplication.getHolidayReplacements()).isEmpty())
            .toList();
    }

    private static Optional<HolidayReplacementEntity> replacementOf(Person person, List<HolidayReplacementEntity> replacements) {
        return replacements.stream().filter(replacement -> replacement.getPerson().equals(person)).findFirst();
    }

    private boolean relevantEntriesChanged(Application oldApplication, Application savedEditedApplication) {
        return !oldApplication.getStartDate().equals(savedEditedApplication.getStartDate())
            || !oldApplication.getEndDate().equals(savedEditedApplication.getEndDate())
            || !oldApplication.getDayLength().equals(savedEditedApplication.getDayLength());
    }
}
