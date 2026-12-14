package de.heinzdanner.produktkompass.product;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface BrandRepository extends JpaRepository<Brand, Long> {
    @EntityGraph(attributePaths = "company")
    @Query("select b from Brand b where lower(b.name) like :pattern escape '!'")
    Page<Brand> search(@Param("pattern") String pattern, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = "company")
    Optional<Brand> findById(Long id);
}
