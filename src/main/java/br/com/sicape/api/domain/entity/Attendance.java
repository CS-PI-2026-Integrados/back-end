package br.com.sicape.api.domain.entity;

import br.com.sicape.api.domain.enums.EmploymentStatus;
import br.com.sicape.api.domain.enums.MediaAssetKind;
import br.com.sicape.api.domain.valueobject.Address;
import br.com.sicape.api.domain.valueobject.Phone;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(indexes = {
    @Index(name = "idx_attendance_district", columnList = "district_id"),
    @Index(name = "idx_attendance_convicted", columnList = "convicted_id"),
    @Index(name = "idx_attendance_process", columnList = "process_id"),
    @Index(name = "idx_attendance_created_at", columnList = "created_at"),
    @Index(name = "idx_attendance_district_created_at", columnList = "district_id, created_at"),
    @Index(name = "idx_attendance_receipt_convicted_photo", columnList = "receipt_convicted_photo_asset_id")
})
public class Attendance extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(nullable = false, updatable = false)
    private Convicted convicted;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(updatable = false)
    private JudicialProcess process;

    @Column(nullable = false, updatable = false)
    private boolean noProcessDeclared;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(nullable = false, updatable = false)
    private JudicialDistrict district;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(nullable = false, updatable = false)
    private User user;

    @Embedded
    private Address address;

    @Embedded
    @AttributeOverride(
        name = "value",
        column = @Column(name = "phone", updatable = false, length = 11)
    )
    private Phone phone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 30)
    private EmploymentStatus employmentStatus;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "photo_asset_id", nullable = false, updatable = false, unique = true)
    private MediaAsset photo;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "receipt_asset_id", unique = true)
    private MediaAsset receipt;

    @Column(updatable = false, length = 1000)
    private String observation;

    @Embedded
    private AttendanceReceiptContext receiptContext;

    public Attendance(
        Convicted convicted,
        JudicialProcess process,
        JudicialDistrict district,
        User user,
        Address address,
        Phone phone,
        EmploymentStatus employmentStatus,
        MediaAsset photo
    ) {
        this(convicted, process, district, user, address, phone, employmentStatus, photo, false);
    }

    public Attendance(Convicted convicted, JudicialProcess process, JudicialDistrict district,
        User user, Address address, Phone phone, EmploymentStatus employmentStatus,
        MediaAsset photo, boolean noProcessDeclared) {
        this(convicted, process, district, user, address, phone, employmentStatus, photo, noProcessDeclared, null);
    }

    public Attendance(Convicted convicted, JudicialProcess process, JudicialDistrict district,
        User user, Address address, Phone phone, EmploymentStatus employmentStatus,
        MediaAsset photo, boolean noProcessDeclared, String observation) {
        if (observation != null && observation.length() > 1000) {
            throw new IllegalArgumentException("A observação deve ter no máximo 1000 caracteres");
        }
        this.observation = observation == null || observation.isBlank() ? null : observation.strip();
        if (convicted == null) {
            throw new IllegalArgumentException("O condenado é obrigatório");
        }
        if ((process == null) != noProcessDeclared) {
            throw new IllegalArgumentException("Informe um processo ou declare sua ausência");
        }
        if (noProcessDeclared && !convicted.getProcesses().isEmpty()) {
            throw new IllegalArgumentException("Apenado com processos vinculados não pode declarar ausência de processo");
        }
        this.noProcessDeclared = noProcessDeclared;
        if (district == null) {
            throw new IllegalArgumentException("A comarca é obrigatória");
        }
        if (user == null) {
            throw new IllegalArgumentException("O usuário responsável é obrigatório");
        }
        if (address == null) {
            throw new IllegalArgumentException("O endereço é obrigatório");
        }
        if (employmentStatus == null) {
            throw new IllegalArgumentException("A situação empregatícia é obrigatória");
        }
        if (photo == null || photo.getKind() != MediaAssetKind.PHOTO) {
            throw new IllegalArgumentException("A foto do atendimento é obrigatória");
        }

        this.convicted = convicted;
        this.process = process;
        this.district = district;
        this.user = user;
        this.address = address;
        this.phone = phone;
        this.employmentStatus = employmentStatus;
        this.photo = photo;
        this.receiptContext = new AttendanceReceiptContext(convicted, process, district, user);
    }

    public void completeReceipt(MediaAsset receipt) {
        if (receipt == null || receipt.getKind() != MediaAssetKind.RECEIPT) {
            throw new IllegalArgumentException("O comprovante deve ser uma mídia do tipo recibo");
        }
        this.receipt = receipt;
    }
}
