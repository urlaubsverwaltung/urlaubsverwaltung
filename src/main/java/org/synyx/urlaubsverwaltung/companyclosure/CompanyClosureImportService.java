package org.synyx.urlaubsverwaltung.companyclosure;

import org.slf4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static java.lang.invoke.MethodHandles.lookup;
import static org.slf4j.LoggerFactory.getLogger;

@Service
public class CompanyClosureImportService {

    private static final Logger LOG = getLogger(lookup().lookupClass());

    private final CompanyClosureRepository companyClosureRepository;
    private final CompanyClosureVersionRepository companyClosureVersionRepository;
    private final CompanyClosureExcludedPersonRepository companyClosureExcludedPersonRepository;

    CompanyClosureImportService(CompanyClosureRepository companyClosureRepository,
                                CompanyClosureVersionRepository companyClosureVersionRepository,
                                CompanyClosureExcludedPersonRepository companyClosureExcludedPersonRepository) {
        this.companyClosureRepository = companyClosureRepository;
        this.companyClosureVersionRepository = companyClosureVersionRepository;
        this.companyClosureExcludedPersonRepository = companyClosureExcludedPersonRepository;
    }

    @Transactional(readOnly = true)
    public List<CompanyClosureEntity> findAllClosures() {
        return companyClosureRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<CompanyClosureVersionEntity> findAllVersions() {
        return companyClosureVersionRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<CompanyClosureExcludedPersonEntity> findAllExcludedPersons() {
        return companyClosureExcludedPersonRepository.findAll();
    }

    /**
     * @param excludedPersons the excluded persons of a closure imported before, with its new id
     */
    @Transactional
    public void importExcludedPersons(List<CompanyClosureExcludedPersonEntity> excludedPersons) {
        companyClosureExcludedPersonRepository.saveAll(excludedPersons);
    }

    @Transactional
    public CompanyClosureEntity importCompanyClosure(CompanyClosureEntity closure, List<CompanyClosureVersionEntity> versions) {
        final CompanyClosureEntity saved = companyClosureRepository.save(closure);
        versions.forEach(version -> version.setCompanyClosureId(saved.getId()));
        companyClosureVersionRepository.saveAll(versions);
        LOG.debug("imported company closure: {}", saved);
        return saved;
    }

    @Transactional
    public void deleteAll() {
        companyClosureExcludedPersonRepository.deleteAll();
        companyClosureVersionRepository.deleteAll();
        companyClosureRepository.deleteAll();
    }
}
