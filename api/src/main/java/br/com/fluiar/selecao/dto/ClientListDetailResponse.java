package br.com.fluiar.selecao.dto;
import br.com.fluiar.selecao.model.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
public record ClientListDetailResponse(UUID id, UUID clientId, boolean canEdit, String name, String description,
        Instant updatedAt, Stats stats, List<ClientRoom> rooms, Signature signature) {
    public static ClientListDetailResponse of(ShoppingList list, Office office, List<User> admins, UUID clientId) {
        var products = list.getRooms().stream().flatMap(room -> room.getProducts().stream()).toList();
        int bought = (int) products.stream().filter(Product::isBought).count();
        var rooms = list.getRooms().stream().map(room -> new ClientRoom(room.getId(), room.getName(), room.getPosition(),
                room.orderedProducts().stream().map(ClientProduct::of).toList())).toList();
        boolean canEdit = list.roleOf(clientId).orElse(null) == ListRole.EDITOR;
        return new ClientListDetailResponse(list.getId(), clientId, canEdit, list.getName(), list.getDescription(), list.getUpdatedAt(),
                new Stats(products.size(), bought, products.size() - bought), rooms,
                new Signature(office.getName(), admins.stream().map(User::getName).toList()));
    }

    public record Stats(int totalProducts, int boughtProducts, int pendingProducts) { }
    public record ClientRoom(UUID id, String name, int position, List<ClientProduct> products) { }
    public record ClientProduct(UUID id, String name, ProductCategoryRef category, BigDecimal quantity,
            ProductUnit unit, BigDecimal unitPrice, String notes, boolean bought,
            String imageUrl, List<ClientNoteResponse> clientNotes, List<ProductLinkDto> links,
            List<ProductTagRef> tags) {
        public static ClientProduct of(Product product) {
            return new ClientProduct(product.getId(), product.getName(), ProductCategoryRef.of(product.getCategory()),
                    product.getQuantity(), product.getUnit(), product.getUnitPrice(), product.getNotes(), product.isBought(),
                    ImageUrls.of(product.getImageId()), ClientNoteResponse.of(product),
                    product.getLinks().stream().map(ProductLinkDto::of).toList(),
                    ProductTagRef.sortedOf(product.getTags()));
        }
    }
    public record Signature(String officeName, List<String> architectNames) { }
}
