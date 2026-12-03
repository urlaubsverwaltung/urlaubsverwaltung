package org.synyx.urlaubsverwaltung.companyclosure.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Reads and writes the exceptions for the backup. The restore needs no delete: the database removes them with their
 * closure, person or application.
 */
@Service
public class CompanyClosureExceptionImportService {

    private final CompanyClosureExceptionRepository repository;

    CompanyClosureExceptionImportService(CompanyClosureExceptionRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<CompanyClosureExceptionEntity> findAll() {
        return repository.findAll();
    }

    @Transactional
    public void importException(CompanyClosureExceptionEntity exception) {
        repository.save(exception);
    }
}
