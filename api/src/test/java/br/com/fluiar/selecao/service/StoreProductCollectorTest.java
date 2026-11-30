package br.com.fluiar.selecao.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class StoreProductCollectorTest {
    @Test void validatesRealImageBytesAndRejectsSpoofedOrOversizedImages() throws Exception {
        var http = mock(SafeStoreHttpClient.class);
        var collector = new StoreProductCollector(http, new StoreProductExtractor());
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", output);
        when(http.get(anyString(), anyInt())).thenReturn(new SafeStoreHttpClient.Response(200, Map.of("content-type", "text/plain"), output.toByteArray()));
        var image = collector.downloadImage("https://cdn.example.com/photo.png");
        assertThat(image).isNotNull();
        assertThat(image.contentType()).isEqualTo("image/png");
        assertThat(image.data()).containsExactly(output.toByteArray());
        for (byte[] data : new byte[][] {new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff}, new byte[5 * 1024 * 1024 + 1], "<html>bad</html>".getBytes()}) {
            when(http.get(anyString(), anyInt())).thenReturn(new SafeStoreHttpClient.Response(200, Map.of(), data));
            assertThatThrownBy(() -> collector.downloadImage("https://cdn.example.com/photo.jpg")).isInstanceOf(br.com.fluiar.selecao.exception.ApiException.class);
        }
    }

    @Test void rejectsImagesAboveThePixelLimitFromTheHeaderAlone() throws Exception {
        var http = mock(SafeStoreHttpClient.class);
        var collector = new StoreProductCollector(http, new StoreProductExtractor());
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(5000, 5000, BufferedImage.TYPE_BYTE_GRAY), "png", output);
        when(http.get(anyString(), anyInt())).thenReturn(new SafeStoreHttpClient.Response(200, Map.of(), output.toByteArray()));
        assertThatThrownBy(() -> collector.downloadImage("https://cdn.example.com/big.png")).isInstanceOf(br.com.fluiar.selecao.exception.ApiException.class);
    }

    @Test void validatesDimensionsWithoutDecodingThePixels() throws Exception {
        var http = mock(SafeStoreHttpClient.class);
        var collector = new StoreProductCollector(http, new StoreProductExtractor());
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(50, 50, BufferedImage.TYPE_INT_RGB), "png", output);
        byte[] truncated = java.util.Arrays.copyOf(output.toByteArray(), output.size() - 30);
        when(http.get(anyString(), anyInt())).thenReturn(new SafeStoreHttpClient.Response(200, Map.of(), truncated));
        assertThat(collector.downloadImage("https://cdn.example.com/photo.png").contentType()).isEqualTo("image/png");
    }

    @Test void storeHttpStatusIsKeptAsTheCauseOfTheCollectionFailure() throws Exception {
        var publicIp = java.net.InetAddress.getByName("8.8.8.8");
        var client = new SafeStoreHttpClient(host -> new java.net.InetAddress[] {publicIp}, (uri, address, limit, deadline) -> new SafeStoreHttpClient.Response(503, Map.of(), new byte[0]));
        var collector = new StoreProductCollector(client, new StoreProductExtractor());
        assertThatThrownBy(() -> collector.preview("https://moveca.com.br/products/chair", null))
                .isInstanceOf(br.com.fluiar.selecao.exception.ApiException.class)
                .hasRootCauseMessage("Store unavailable status=503");
    }

    private static final String UNKNOWN_PAGE = "https://shop.example.com/p/chair";
    private static final String UNKNOWN_HTML = """
            <script type="application/ld+json">{"@type":"Product","url":"https://shop.example.com/p/chair","sku":"c1","name":"Chair",
            "image":"https://cdn.example.com/chair.png","offers":{"@type":"Offer","price":"150.00","priceCurrency":"BRL"}}</script>""";

    private StoreProductCollector collectorServing(int status, String html) throws Exception {
        var publicIp = java.net.InetAddress.getByName("8.8.8.8");
        var client = new SafeStoreHttpClient(host -> new java.net.InetAddress[] {publicIp},
                (uri, address, limit, deadline) -> new SafeStoreHttpClient.Response(status, Map.of(), html.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        return new StoreProductCollector(client, new StoreProductExtractor());
    }

    @Test void previewAcceptsAnyPublicHttpsStoreAndLeavesTheStoreEmpty() throws Exception {
        var preview = collectorServing(200, UNKNOWN_HTML).preview(UNKNOWN_PAGE, null);
        assertThat(preview.store()).isNull();
        assertThat(preview.name()).isEqualTo("Chair");
        assertThat(preview.unitPrice()).isEqualByComparingTo("150.00");
        assertThat(preview.imageUrl()).isEqualTo("https://cdn.example.com/chair.png");
        assertThat(preview.resolution()).isEqualTo(br.com.fluiar.selecao.dto.ProductImportPreview.Resolution.RESOLVED);
    }

    @Test void previewOfAnUnknownStoreStillFailsWithTheSameMessageWhenThePageFails() throws Exception {
        assertThatThrownBy(() -> collectorServing(403, "").preview(UNKNOWN_PAGE, null))
                .isInstanceOf(br.com.fluiar.selecao.exception.ApiException.class)
                .hasRootCauseMessage("Store unavailable status=403");
    }

    @Test void previewRejectsNonHttpsAndOtherPortsBeforeConnecting() throws Exception {
        var publicIp = java.net.InetAddress.getByName("8.8.8.8");
        var client = new SafeStoreHttpClient(host -> new java.net.InetAddress[] {publicIp}, (uri, address, limit, deadline) -> { throw new AssertionError("must not connect"); });
        var collector = new StoreProductCollector(client, new StoreProductExtractor());
        for (String url : new String[] {"http://shop.example.com/a", "https://shop.example.com:8443/a"}) {
            assertThatThrownBy(() -> collector.preview(url, null)).as(url).isInstanceOf(br.com.fluiar.selecao.exception.ApiException.class).hasRootCauseMessage("Invalid destination");
        }
    }

    @Test void previewRejectsNonPublicDestinationsBeforeConnecting() {
        var client = new SafeStoreHttpClient(host -> new java.net.InetAddress[] {java.net.InetAddress.getLoopbackAddress()}, (uri, address, limit, deadline) -> { throw new AssertionError("must not connect"); });
        assertThatThrownBy(() -> new StoreProductCollector(client, new StoreProductExtractor()).preview("https://shop.example.com/a", null))
                .isInstanceOf(br.com.fluiar.selecao.exception.ApiException.class).hasRootCauseMessage("Non-public destination");
    }

    @Test @org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
    void importPreviewLogsEachAttemptWithTheHostOnly(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
        collectorServing(200, UNKNOWN_HTML).importPreview(UNKNOWN_PAGE + "?utm=secret", null);
        assertThat(output.getOut()).contains("product.import result=ok host=shop.example.com store=unknown resolution=resolved").doesNotContain("secret");
        assertThatThrownBy(() -> collectorServing(403, "").importPreview(UNKNOWN_PAGE + "?utm=secret", null));
        assertThatThrownBy(() -> collectorServing(200, "").importPreview("not a url", null));
        assertThat(output.getOut()).contains("product.import result=failed host=shop.example.com reason=Store unavailable status=403")
                .contains("product.import result=failed host=invalid reason=Invalid destination").doesNotContain("secret");
    }

    @Test @org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
    void importPreviewLogsUnresolvedPagesAndRejectedImages(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
        collectorServing(200, "<html>no product data</html>").importPreview(UNKNOWN_PAGE, null);
        assertThat(output.getOut()).contains("product.import result=unresolved host=shop.example.com store=unknown");
        var publicIp = java.net.InetAddress.getByName("8.8.8.8");
        var client = new SafeStoreHttpClient(host -> new java.net.InetAddress[] {host.equals("cdn.example.com") ? java.net.InetAddress.getLoopbackAddress() : publicIp},
                (uri, address, limit, deadline) -> new SafeStoreHttpClient.Response(200, Map.of(), UNKNOWN_HTML.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        var preview = new StoreProductCollector(client, new StoreProductExtractor()).importPreview(UNKNOWN_PAGE, null);
        assertThat(preview.resolution()).isEqualTo(br.com.fluiar.selecao.dto.ProductImportPreview.Resolution.UNRESOLVED);
        assertThat(output.getOut()).contains("product.import result=unresolved host=shop.example.com store=unknown reason=image Non-public destination");
    }

    @Test @org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
    void previewDoesNotLogImportLinesBecauseSyncAndBindingShareIt(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
        collectorServing(200, UNKNOWN_HTML).preview(UNKNOWN_PAGE, null);
        assertThat(output.getOut()).doesNotContain("product.import");
    }

    @Test void canonicalRedirectRetainsChosenVariantAndUsesFinalPageForRelativeImages() throws Exception {
        var publicIp = java.net.InetAddress.getByName("8.8.8.8");
        String original = "https://moveca.com.br/old?variant=blue";
        String canonical = "https://moveca.com.br/products/new";
        String html = new String(getClass().getResourceAsStream("/stores/moveca.html").readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                .replace("https://moveca.com.br/products/banqueta-ocean", canonical)
                .replace("https://cdn.shopify.com/ocean.png", "images/photo.png");
        var client = new SafeStoreHttpClient(host -> new java.net.InetAddress[] {publicIp}, (uri, address, limit, deadline) -> {
            if (uri.getPath().equals("/old")) return new SafeStoreHttpClient.Response(302, Map.of("location", canonical), new byte[0]);
            return new SafeStoreHttpClient.Response(200, Map.of(), html.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        });
        var preview = new StoreProductCollector(client, new StoreProductExtractor()).preview(original, null);
        assertThat(preview.sourceUrl()).isEqualTo(canonical);
        assertThat(preview.variantId()).isEqualTo("blue");
        assertThat(preview.unitPrice()).isEqualByComparingTo("999.90");
        assertThat(preview.imageUrl()).isEqualTo("https://moveca.com.br/products/images/photo.png");
        assertThat(preview.resolution()).isEqualTo(br.com.fluiar.selecao.dto.ProductImportPreview.Resolution.RESOLVED);
    }

}
