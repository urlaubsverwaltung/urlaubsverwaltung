package org.synyx.urlaubsverwaltung.companyclosure.web;

import java.util.List;

/**
 * @param entries the entries of the year, the latest first
 */
record CompanyClosureTimelineYear(int year, List<CompanyClosureTimelineEntry> entries) {
}
