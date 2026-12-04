package org.synyx.urlaubsverwaltung.application.application;

/**
 * Published when the office cancels an application that belongs to a company closure.
 */
public record ApplicationOfCompanyClosureCancelledEvent(Application application) {
}
