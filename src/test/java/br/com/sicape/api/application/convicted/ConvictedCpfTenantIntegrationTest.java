package br.com.sicape.api.application.convicted;

import static org.assertj.core.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import br.com.sicape.api.application.convicted.dto.request.*;
import br.com.sicape.api.application.convicted.service.ConvictedFinder;
import br.com.sicape.api.application.convicted.usecase.*;
import br.com.sicape.api.application.common.dto.request.AddressRequest;
import br.com.sicape.api.application.oauth.AuthContext;
import br.com.sicape.api.domain.entity.*;
import br.com.sicape.api.domain.enums.EmploymentStatus;
import br.com.sicape.api.domain.exception.*;
import br.com.sicape.api.domain.repository.ConvictedRepository;
import br.com.sicape.api.domain.valueobject.*;

@DataJpaTest(showSql = false, properties = {
    "spring.datasource.url=jdbc:h2:mem:cpf-tenant;MODE=MySQL;NON_KEYWORDS=USER,VALUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa",
    "spring.datasource.password=", "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CreateConvictedUseCase.class, UpdateConvictedUseCase.class, ConvictedFinder.class})
class ConvictedCpfTenantIntegrationTest {
    @Autowired TestEntityManager em;
    @Autowired CreateConvictedUseCase create;
    @Autowired UpdateConvictedUseCase update;
    @Autowired ConvictedRepository repository;
    @Autowired ConvictedFinder finder;
    AuthContext first;
    AuthContext second;

    @BeforeEach void setup() {
        first = auth("Primeira comarca");
        second = auth("Segunda comarca");
    }

    @Test void preservesLegacyCpfColumnAndValues() {
        var a = create.execute(request("52998224725"), first);
        em.flush();
        var stored = em.getEntityManager().createNativeQuery("select value from convicted where uuid = :uuid")
            .setParameter("uuid", a.id()).getSingleResult();
        assertThat(stored).isEqualTo("52998224725");
        em.clear();
        assertThat(finder.find(a.id(), first).getCpf().masked()).isEqualTo("***.982.247-**");
        var columns = em.getEntityManager().createNativeQuery(
            "select column_name from information_schema.columns where table_name = 'CONVICTED'").getResultList();
        assertThat(columns).contains("VALUE").doesNotContain("CPF");
    }

    @Test void createsSameCpfInDifferentDistrictsAndKeepsReadsIsolated() {
        var a = create.execute(request("52998224725"), first);
        em.flush();
        var b = create.execute(request("529.982.247-25"), second);
        em.flush();
        assertThat(a.id()).isNotEqualTo(b.id());
        assertThatThrownBy(() -> finder.find(a.id(), second)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> finder.find(b.id(), first)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test void rejectsDuplicateInSameDistrict() {
        create.execute(request("52998224725"), first);
        assertThatThrownBy(() -> create.execute(request("529.982.247-25"), first))
            .isInstanceOf(ConflictException.class);
    }

    @Test void updatesToForeignCpfAndAllowsKeepingOwnCpf() {
        create.execute(request("52998224725"), first);
        var other = create.execute(request("39053344705"), second);
        var change = new UpdateConvictedRequest();
        change.setCpf("529.982.247-25");
        update.execute(other.id(), change, second);
        em.flush();
        update.execute(other.id(), change, second);
        em.flush();
        assertThat(finder.find(other.id(), second).getCpf()).isEqualTo(Cpf.of("52998224725"));
    }

    @Test void rejectsUpdateToAnotherCpfInOwnDistrict() {
        create.execute(request("52998224725"), first);
        var other = create.execute(request("39053344705"), first);
        var change = new UpdateConvictedRequest();
        change.setCpf("52998224725");
        assertThatThrownBy(() -> update.execute(other.id(), change, first)).isInstanceOf(ConflictException.class);
    }

    @Test void databaseRejectsDuplicateEvenWhenApplicationCheckIsBypassed() {
        create.execute(request("52998224725"), first);
        em.flush();
        var duplicate = new Convicted("Outro apenado", Cpf.of("52998224725"), null, null,
            new Address("12345678", "Rua", "10", null, "Centro", "Cidade", "SP"),
            EmploymentStatus.UNEMPLOYED, first.district());
        assertThatThrownBy(() -> repository.saveAndFlush(duplicate)).isInstanceOf(DataIntegrityViolationException.class);
    }

    AuthContext auth(String name) {
        var district = new JudicialDistrict();
        district.setName(name);
        return new AuthContext(null, em.persistAndFlush(district), null);
    }

    CreateConvictedRequest request(String cpf) {
        return new CreateConvictedRequest("Apenado de teste", cpf, null, null,
            new AddressRequest("12345678", "Rua", "10", null, "Centro", "Cidade", "SP"),
            EmploymentStatus.UNEMPLOYED, List.of(), true);
    }
}
