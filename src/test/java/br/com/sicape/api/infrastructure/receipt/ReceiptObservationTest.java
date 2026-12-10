package br.com.sicape.api.infrastructure.receipt;

import static org.assertj.core.api.Assertions.assertThat;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import br.com.sicape.api.application.attendance.receipt.ReceiptSnapshot;
import br.com.sicape.api.application.common.media.MediaContent;

class ReceiptObservationTest {
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Observação <teste> & confirmação\nSegunda linha", "Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa Observação longa "})
    void rendersOptionalObservation(String observation) throws Exception {
        var renderer = new ReceiptPdfRendererImpl();
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "png", bytes);
        var photo = new MediaContent(bytes.toByteArray(), "image/png");
        var snapshot = new ReceiptSnapshot(UUID.randomUUID(), Instant.now(), "Rua Central, 10",
            null, "Trabalho formal", "Nome", "529.982.247-25", null, "Comarca", "Vara",
            "Operador", "PROTOCOLO", renderer.template(), renderer.logoSha256(), observation);
        try (var document = Loader.loadPDF(renderer.render(snapshot, photo, photo))) {
            var text = new PDFTextStripper().getText(document);
            assertThat(text).doesNotContain("{{observationSection}}");
            if (observation != null && !observation.isEmpty()) {
                assertThat(text).contains("Observação:");
                if (observation.contains("<teste>"))
                    assertThat(text).contains("<teste> & confirmação", "Segunda linha");
                else assertThat(text.replaceAll("\\s+", " ").split("Observação longa", -1)).hasSize(61);
            } else assertThat(text).doesNotContain("Observação:");
        }
    }
}
