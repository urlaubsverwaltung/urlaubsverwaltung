package org.synyx.urlaubsverwaltung.companyclosure.web;

/**
 * A closure the timeline can be narrowed to.
 *
 * @param name name of the closure in the language of the reader
 */
record CompanyClosureFilterDto(Long id, String name) {
}
