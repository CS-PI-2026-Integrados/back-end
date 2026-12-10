package br.com.sicape.api.application.attendance;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.params.ParameterizedTest;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import br.com.sicape.api.application.attendance.receipt.*;
import br.com.sicape.api.application.attendance.usecase.GetAttendanceReceiptUseCase;
import br.com.sicape.api.application.common.media.MediaAssetStore;
import br.com.sicape.api.application.common.media.MediaContent;
import br.com.sicape.api.application.oauth.AuthContext;
import br.com.sicape.api.domain.entity.*;
import br.com.sicape.api.domain.enums.*;
import br.com.sicape.api.domain.exception.ResourceNotFoundException;
import br.com.sicape.api.domain.repository.*;
import br.com.sicape.api.domain.valueobject.*;
import jakarta.persistence.EntityManager;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:receipt-integration;MODE=MySQL;NON_KEYWORDS=USER,VALUE;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.jpa.hibernate.ddl-auto=create-drop",
    "jwt.secret=chave-de-teste-com-pelo-menos-32-bytes",
    "jwt.issuer=sicape-api",
    "jwt.access-token-duration=15m"
})
@ActiveProfiles("development")
class AttendanceReceiptPersistenceTest {
    @Autowired private GetAttendanceReceiptUseCase useCase;
    @Autowired private br.com.sicape.api.application.attendance.usecase.CreateAttendanceUseCase createUseCase;
    @Autowired private AttendanceRepository attendances;
    @Autowired private JudicialDistrictRepository districts;
    @Autowired private JudicialProcessRepository processes;
    @Autowired private ConvictedRepository convicteds;
    @Autowired private UserRepository users;
    @Autowired private MediaAssetRepository assets;
    @Autowired private EntityManager entityManager;

    @MockitoBean private MediaAssetStore media;
    @MockitoBean private ReceiptPdfRenderer renderer;

    static java.util.stream.Stream<org.junit.jupiter.params.provider.Arguments> receiptCases() {
        return java.util.stream.Stream.of(
            org.junit.jupiter.params.provider.Arguments.of(null, false),
            org.junit.jupiter.params.provider.Arguments.of("11988881001", false),
            org.junit.jupiter.params.provider.Arguments.of(null, true),
            org.junit.jupiter.params.provider.Arguments.of("11988881001", true));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("receiptCases")
    @Transactional
    void persistsReceiptAndServesOnlySameDistrictWithoutRegeneration(String phoneNumber, boolean absent) {
        var phone = phoneNumber == null ? null : Phone.of(phoneNumber);
        var district = new JudicialDistrict();
        district.setName("Comarca Central");
        district = districts.saveAndFlush(district);
        var otherDistrict = new JudicialDistrict();
        otherDistrict.setName("Outra Comarca");
        otherDistrict = districts.saveAndFlush(otherDistrict);
        var user = users.saveAndFlush(new User("Operador", Cpf.of("52998224725"),
            "operador-receipt@test.local", "hash", UserRole.OPERATOR, district));
        var address = new Address("12345678", "Rua Central", "10", null, "Centro", "Cidade", "SP");
        var convicted = convicteds.saveAndFlush(new Convicted("Arthur Morgan", Cpf.of("11144477735"),
            LocalDate.of(1990, 1, 1), phone, address,
            EmploymentStatus.FORMAL_WORK, district));
        var process = processes.saveAndFlush(new JudicialProcess("TEST-" + UUID.randomUUID(),
            ProcessStatus.ACTIVE, district));
        var photo = assets.saveAndFlush(new MediaAsset(UUID.randomUUID(), UUID.randomUUID().toString(),
            "image/png", 3, MediaAssetKind.PHOTO));
        var convictedPhoto = assets.saveAndFlush(new MediaAsset(UUID.randomUUID(), UUID.randomUUID().toString(),
            "image/png", 3, MediaAssetKind.PHOTO));
        convicted.completePhoto(convictedPhoto);
        convicteds.saveAndFlush(convicted);
        var receipt = assets.saveAndFlush(new MediaAsset(UUID.randomUUID(), UUID.randomUUID().toString(),
            "application/pdf", 8, MediaAssetKind.RECEIPT));
        if (!absent) {
            convicted.replaceProcesses(java.util.List.of(new ConvictedProcess(convicted, process, true)));
        }
        var photoBytes = AttendanceValidationTest.jpeg(3);
        when(media.save(photoBytes, "image/jpeg", MediaAssetKind.PHOTO)).thenReturn(photo);
        var request = new br.com.sicape.api.application.attendance.dto.CreateAttendanceRequest(
            convicted.getUuid(), absent ? null : process.getUuid(),
            new br.com.sicape.api.application.common.dto.request.AddressRequest(
                "12345678", "Rua Central", "10", null, "Centro", "Cidade", "SP"),
            phoneNumber, EmploymentStatus.FORMAL_WORK, absent);
        var forbiddenAuth = new AuthContext(user, otherDistrict, null);
        assertThatThrownBy(() -> createUseCase.execute(request, photoBytes, "image/jpeg", forbiddenAuth))
            .isInstanceOf(ResourceNotFoundException.class);
        var created = createUseCase.execute(request, photoBytes, "image/jpeg", new AuthContext(user, district, null));
        var attendance = attendances.findByUuidAndDistrict(created.id(), district).orElseThrow();
        assertThat(convicted.isNoProcessDeclared()).isEqualTo(absent);
        var id = attendance.getUuid();
        byte[] pdf = "%PDF-1.7".getBytes();
        when(media.read(argThat(asset -> asset != null && photo.getUuid().equals(asset.getUuid()))))
            .thenReturn(new MediaContent(new byte[]{1, 2, 3}, "image/png"));
        when(media.read(argThat(asset -> asset != null && convictedPhoto.getUuid().equals(asset.getUuid()))))
            .thenReturn(new MediaContent(new byte[]{4, 5, 6}, "image/png"));
        when(media.read(argThat(asset -> asset != null && receipt.getUuid().equals(asset.getUuid()))))
            .thenReturn(new MediaContent(pdf, "application/pdf"));
        when(media.save(pdf, "application/pdf", MediaAssetKind.RECEIPT)).thenReturn(receipt);
        when(renderer.template()).thenReturn("<html>" + "x".repeat(2048) + "</html>");
        when(renderer.logoSha256()).thenReturn("logo-hash");
        when(renderer.render(any(), any(), any())).thenReturn(pdf);

        // Linking a real process later must not change the historical receipt context.
        if (absent) {
            convicted.replaceProcesses(java.util.List.of(new ConvictedProcess(convicted, process, true)));
            assertThat(convicted.isNoProcessDeclared()).isFalse();
        }

        // Changes made before the first PDF request must not rewrite the attendance identity.
        convicted.updateName("Nome alterado depois do atendimento");
        convicted.updateCpf(Cpf.of("39053344705"));
        var currentPhoto = assets.saveAndFlush(new MediaAsset(UUID.randomUUID(), UUID.randomUUID().toString(),
            "image/png", 3, MediaAssetKind.PHOTO));
        convicted.completePhoto(currentPhoto);
        user.setName("Nome atual do operador");
        district.setName("Nome atual da comarca");
        entityManager.flush();
        entityManager.clear();

        var first = useCase.execute(id, new AuthContext(user, district, null));
        assertThat(first.bytes()).isEqualTo(pdf);
        entityManager.clear();
        var persisted = attendances.findByUuidAndDistrict(id, district).orElseThrow();
        assertThat(persisted.getPhone()).isEqualTo(phone);
        assertThat(persisted.isNoProcessDeclared()).isEqualTo(absent);
        assertThat(persisted.getProcess() == null).isEqualTo(absent);
        assertThat(persisted.getConvicted().getStatus()).isEqualTo(ConvictedStatus.ACTIVE);
        assertThat(persisted.getReceipt().getUuid()).isEqualTo(receipt.getUuid());
        assertThat(useCase.execute(id, new AuthContext(user, district, null)).bytes()).isEqualTo(pdf);
        var forbiddenDistrict = otherDistrict;
        assertThatThrownBy(() -> useCase.execute(id, new AuthContext(user, forbiddenDistrict, null)))
            .isInstanceOf(ResourceNotFoundException.class);
        var snapshotCaptor = ArgumentCaptor.forClass(ReceiptSnapshot.class);
        verify(renderer, times(1)).render(snapshotCaptor.capture(), any(), any());
        assertThat(snapshotCaptor.getValue().processNumber()).isEqualTo(absent ? null : process.getNumber());
        assertThat(snapshotCaptor.getValue().phone()).isEqualTo(phone == null ? null : "(11) 98888-1001");
        assertThat(snapshotCaptor.getValue().templateXhtml()).hasSizeGreaterThan(2048);
        assertThat(snapshotCaptor.getValue().logoSha256()).isEqualTo("logo-hash");
        assertThat(snapshotCaptor.getValue().convictedName()).isEqualTo("Arthur Morgan");
        assertThat(snapshotCaptor.getValue().convictedCpf()).isEqualTo("111.444.777-35");
        assertThat(snapshotCaptor.getValue().operatorName()).isEqualTo("Operador");
        assertThat(snapshotCaptor.getValue().districtName()).isEqualTo("Comarca Central");
        verify(media).read(argThat(asset -> asset != null && convictedPhoto.getUuid().equals(asset.getUuid())));
        verify(media, never()).read(argThat(asset -> asset != null && currentPhoto.getUuid().equals(asset.getUuid())));
        verify(media, times(1)).save(pdf, "application/pdf", MediaAssetKind.RECEIPT);
    }
}
