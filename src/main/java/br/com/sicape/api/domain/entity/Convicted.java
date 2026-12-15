package br.com.sicape.api.domain.entity;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.hibernate.annotations.BatchSize;

import br.com.sicape.api.domain.enums.ConvictedStatus;
import br.com.sicape.api.domain.enums.EmploymentStatus;
import br.com.sicape.api.domain.enums.MediaAssetKind;
import br.com.sicape.api.domain.enums.ProcessStatus;
import br.com.sicape.api.domain.exception.ConflictException;
import br.com.sicape.api.domain.valueobject.Address;
import br.com.sicape.api.domain.valueobject.Cpf;
import br.com.sicape.api.domain.valueobject.Phone;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(uniqueConstraints = @UniqueConstraint(
    name = "uk_convicted_district_cpf_value", columnNames = {"district_id", "value"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Convicted extends BaseEntity {
    @Column(nullable = false, length = 255)
    private String name;

    @Embedded
    @AttributeOverride(name = "value",
        column = @Column(name = "value", nullable = false, length = 11))
    private Cpf cpf;

    private LocalDate birthDate;

    @Embedded
    private Phone phone;

    @Embedded
    private Address address;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private EmploymentStatus employmentStatus;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ConvictedStatus status = ConvictedStatus.ACTIVE;

    @Column(nullable = false)
    private boolean noProcessDeclared;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "photo_asset_id", unique = true)
    private MediaAsset photo;

    private Instant deactivatedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    private User deactivatedBy;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private JudicialDistrict district;

    @OneToMany(mappedBy = "convicted", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 50)
    private List<ConvictedProcess> processes = new ArrayList<>();

    public Convicted(
        String name,
        Cpf cpf,
        LocalDate birthDate,
        Phone phone,
        Address address,
        EmploymentStatus employmentStatus,
        JudicialDistrict district
    ) {
        updateName(name);
        this.cpf = cpf;
        updateBirthDate(birthDate);
        updatePhone(phone);
        this.address = address;
        this.employmentStatus = employmentStatus;
        this.district = district;
    }

    public void updateName(String name) {
        ensureActive();
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("O nome é obrigatório");
        }
        this.name = name.trim();
    }

    public void updateCpf(Cpf cpf) {
        ensureActive();
        if (cpf == null) {
            throw new IllegalArgumentException("O CPF é obrigatório");
        }
        this.cpf = cpf;
    }

    public void updateBirthDate(LocalDate birthDate) {
        ensureActive();
        if (birthDate != null && birthDate.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("A data de nascimento não pode ser futura");
        }
        this.birthDate = birthDate;
    }

    public void updatePhone(Phone phone) {
        ensureActive();
        this.phone = phone;
    }

    public void updateAddress(Address address) {
        ensureActive();
        if (address == null) {
            throw new IllegalArgumentException("O endereço é obrigatório");
        }
        this.address = address;
    }

    public void updateEmploymentStatus(EmploymentStatus employmentStatus) {
        ensureActive();
        this.employmentStatus = employmentStatus;
    }

    public void replaceProcesses(Collection<ConvictedProcess> newProcesses) {
        ensureActive();
        if (!newProcesses.isEmpty()
            && newProcesses.stream().filter(ConvictedProcess::isPrincipal).count() != 1) {
            throw new IllegalArgumentException("Informe exatamente um processo principal");
        }
        this.processes.clear();
        this.processes.addAll(newProcesses);
        if (!newProcesses.isEmpty()) {
            this.noProcessDeclared = false;
        }
    }

    public void updateNoProcessDeclared(boolean declared) {
        ensureActive();
        if (declared && !processes.isEmpty()) {
            throw new IllegalArgumentException("Apenado com processos vinculados não pode declarar ausência de processo");
        }
        this.noProcessDeclared = declared;
    }

    public boolean hasActiveProcess() {
        return processes.stream().anyMatch(link -> link.getProcess().getStatus() == ProcessStatus.ACTIVE);
    }

    public void completePhoto(MediaAsset photo) {
        ensureActive();
        if (photo == null || photo.getKind() != MediaAssetKind.PHOTO) {
            throw new IllegalArgumentException("A foto deve ser uma mídia do tipo foto");
        }
        this.photo = photo;
    }

    public void ensureActive() {
        if (status != ConvictedStatus.ACTIVE) {
            throw new ConflictException("status", "Reative o apenado antes de alterar seus dados, processos ou foto.");
        }
    }

    public void updateStatus(ConvictedStatus status, User user) {
        if (status == null) {
            throw new IllegalArgumentException("O status é obrigatório");
        }
        if (this.status == status) {
            return;
        }
        if (status == ConvictedStatus.INACTIVE && hasActiveProcess()) {
            throw new ConflictException("status", "Não é possível inativar um apenado vinculado a processo ativo.");
        }
        this.status = status;
        this.deactivatedAt = status == ConvictedStatus.INACTIVE ? Instant.now() : null;
        this.deactivatedBy = status == ConvictedStatus.INACTIVE ? user : null;
    }
}
