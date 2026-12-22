package br.com.fluiar.selecao.repository;

import br.com.fluiar.selecao.model.ProductTag;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ProductTagRepository extends JpaRepository<ProductTag, UUID> {

    record OrderedSummary(UUID id, String name, int displayOrder, long productCount) {
    }

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from ProductTag t where t.id = :id and t.officeId = :officeId and t.deletedAt is null")
    Optional<ProductTag> findActiveForUpdate(UUID id, UUID officeId);

    Optional<ProductTag> findByOfficeIdAndNameKey(UUID officeId, String nameKey);

    List<ProductTag> findByIdInAndOfficeIdAndDeletedAtIsNull(Collection<UUID> ids, UUID officeId);

    /** The service sorts the result, so the query has no {@code order by}. */
    @Query("""
            select new br.com.fluiar.selecao.repository.ProductTagRepository$OrderedSummary(
                    t.id, t.name, t.displayOrder, (select count(p.id) from Product p join p.tags pt where pt = t))
            from ProductTag t
            where t.officeId = :officeId and t.deletedAt is null
            """)
    List<OrderedSummary> findActiveOrderedSummaries(UUID officeId);

    @Query("select count(p.id) from Product p join p.tags t where t.id = :tagId")
    long countProducts(UUID tagId);
}
