package it.eufonica.catalogqueryservice.service;

import it.eufonica.catalogqueryservice.dto.album.AlbumFullResponseDTO;
import it.eufonica.catalogqueryservice.dto.album.AlbumSearchFiltersDTO;
import it.eufonica.catalogqueryservice.dto.album.AlbumShortResponseDTO;
import it.eufonica.catalogqueryservice.repository.ArtistRepository;
import it.eufonica.catalogqueryservice.security.ArtistAccessGuard;
import it.eufonica.security.CurrentCallerProvider;
import it.eufonica.web.dto.PageResponseDTO;
import it.eufonica.exception.CommonErrorReason;
import it.eufonica.exception.client.BadRequestException;
import it.eufonica.exception.client.NotFoundException;
import it.eufonica.catalogqueryservice.mapper.AlbumMapper;
import it.eufonica.catalogqueryservice.model.AlbumContainsRead;
import it.eufonica.catalogqueryservice.model.AlbumRead;
import it.eufonica.catalogqueryservice.model.ArtAlbumRead;
import it.eufonica.catalogqueryservice.model.ArtistRead;
import it.eufonica.catalogqueryservice.repository.AlbumContainsRepository;
import it.eufonica.catalogqueryservice.repository.AlbumRepository;
import it.eufonica.catalogqueryservice.repository.ArtAlbumRepository;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@RequiredArgsConstructor @Slf4j
@Service @Transactional
public class AlbumQueryServiceImpl implements AlbumQueryService {
    private final AlbumRepository albumRepository;
    private final ArtAlbumRepository artAlbumRepository;
    private final AlbumContainsRepository albumContainsRepository;
    private final AlbumMapper albumMapper;
    private final ArtistAccessGuard accessGuard;
    private final CurrentCallerProvider currentCaller;
    private final ArtistRepository artistRepository;

    @Value("${ALBUM_PAGE_MAX_SIZE:50}")
    private Integer maxPageSize;

    private @NonNull List<Predicate> buildCommonPredicates(
            AlbumSearchFiltersDTO filters,
            Root<AlbumRead> root, CriteriaQuery<?> query,
            CriteriaBuilder criteriaBuilder
    ) {
        List<Predicate> predicates = new ArrayList<>();

        // Add more predicate depending on if the filter's attributes are null
        // Name
        if (filters.getName() != null) {
            String escapedName = filters.getName()
                    .replace("\\", "\\\\")
                    .replace("%", "\\%")
                    .replace("_", "\\_");
            predicates.add(
                    criteriaBuilder.like(criteriaBuilder.lower(root.get("name")),
                            "%" + escapedName.toLowerCase() + "%", '\\')
            );
            log.trace("Added filter name LIKE %{}%.", filters.getName());
        }

        // Minimum songs
        if (filters.getMinSongs() != null && filters.getMinSongs() > 0) {
            var albumsWithEnoughSongs = query.subquery(UUID.class);
            var albumContainsRoot = albumsWithEnoughSongs.from(AlbumContainsRead.class);

            albumsWithEnoughSongs.select(albumContainsRoot.get("albumId"))
                    .groupBy(albumContainsRoot.get("albumId"))
                    .having(criteriaBuilder.ge(criteriaBuilder.count(albumContainsRoot), (long) filters.getMinSongs()));

            predicates.add(root.get("id").in(albumsWithEnoughSongs));
            log.trace("Added filter songCount >= {}", filters.getMinSongs());
        }

        return predicates;
    }

    private Specification<AlbumRead> buildSpecification(AlbumSearchFiltersDTO filters, String artistName) {
        return ((root, query, criteriaBuilder) -> {
            List<Predicate> predicates = buildCommonPredicates(filters, root, query, criteriaBuilder);

            // Artist name
            if (artistName != null) {
                String escapedArtistName = artistName
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_");

                var subquery = query.subquery(Long.class);
                var artAlbumRoot = subquery.from(ArtAlbumRead.class);
                var artistRoot = subquery.from(ArtistRead.class);

                Predicate artAlbumLinkedToAlbum = criteriaBuilder.equal(artAlbumRoot.get("albumId"), root.get("id"));
                Predicate artAlbumLinkedToArtist = criteriaBuilder.equal(artAlbumRoot.get("artistId"), artistRoot.get("id"));
                Predicate artistNameMatches = criteriaBuilder.like(criteriaBuilder.lower(artistRoot.get("name")),
                        "%" + escapedArtistName.toLowerCase() + "%", '\\');

                subquery.select(criteriaBuilder.literal(1L))
                        .where(criteriaBuilder.and(artAlbumLinkedToAlbum, artAlbumLinkedToArtist, artistNameMatches));

                predicates.add(criteriaBuilder.exists(subquery));
                log.trace("Added filter artistName LIKE %{}%.", escapedArtistName.toLowerCase());
            }

            return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
        });
    }

    private Specification<AlbumRead> buildSpecification(AlbumSearchFiltersDTO filters, UUID artistId) {
        return ((root, query, criteriaBuilder) -> {
            List<Predicate> predicates = buildCommonPredicates(filters, root, query, criteriaBuilder);

            // Artist id
            if (artistId != null) {
                var subquery = query.subquery(Long.class);
                var artAlbumRoot = subquery.from(ArtAlbumRead.class);

                Predicate artAlbumLinkedToAlbum = criteriaBuilder.equal(artAlbumRoot.get("albumId"), root.get("id"));
                Predicate artAlbumLinkedToArtist = criteriaBuilder.equal(artAlbumRoot.get("artistId"), artistId);

                subquery.select(criteriaBuilder.literal(1L))
                        .where(criteriaBuilder.and(artAlbumLinkedToAlbum, artAlbumLinkedToArtist));
                predicates.add(criteriaBuilder.exists(subquery));
                log.trace("Added filter artistId = {}.", artistId);
            }

            return criteriaBuilder.and(predicates.toArray(new Predicate[0]));
        });
    }

    @Override
    @Cacheable(value = "albums", key = "#albumId")
    public AlbumFullResponseDTO findAlbumById(UUID albumId) {
        AlbumRead found = albumRepository.findById(albumId)
                .orElseThrow(
                        () -> new NotFoundException("Could not find any album with the given id " + albumId + ".",
                                CommonErrorReason.RESOURCE_NOT_FOUND)
                );
        log.trace("Found album {}.", found);

        AlbumFullResponseDTO response = albumMapper.toFullResponse(found);
        log.trace("Mapped album {}", response);

        for (ArtAlbumRead art : artAlbumRepository.findByAlbumId(albumId)) {
            response.getArtistIds().add(art.getArtistId());
            log.trace("Added artist (artistId={}) to response (albumId={}).", art.getArtistId(), albumId);
        }

        for (AlbumContainsRead songLink : albumContainsRepository.findByAlbumId(albumId)) {
            response.getSongIds().add(songLink.getSongId());
            log.trace("Added song (songId={}) to response (albumId={}).", songLink.getSongId(), albumId);
        }

        return response;
    }

    private boolean hasKnownArtistName(ArtAlbumRead link, Map<UUID, String> artistNameById) {
        return artistNameById.containsKey(link.getArtistId());
    }

    private String artistNameOf(ArtAlbumRead link, Map<UUID, String> artistNameById) {
        return artistNameById.get(link.getArtistId());
    }

    /**
     * Adds the missing field {@code artistNames} to each {@code AlbumShortResponseDTO}
     * in the given list
     *
     * @param albums The albums to add the field artistNames to
     * @return A list of dto with the artist names for each album in {@code albums}
     */
    private List<AlbumShortResponseDTO> enrichAlbumShort(List<AlbumShortResponseDTO> albums) {
        Set<UUID> albumIds = albums.stream()
                .map(AlbumShortResponseDTO::getId)
                .collect(Collectors.toSet());

        List<ArtAlbumRead> artAlbumLinks = artAlbumRepository.findByAlbumIdIn(albumIds);

        Map<UUID, String> artistNameById = artistRepository.findAllById(
                        artAlbumLinks.stream()
                                .map(ArtAlbumRead::getArtistId)
                                .collect(Collectors.toSet())
                )
                .stream()
                .collect(Collectors.toMap(ArtistRead::getId, ArtistRead::getName));

        Map<UUID, Set<String>> artistNamesByAlbum = artAlbumLinks.stream()
                .filter(link -> hasKnownArtistName(link, artistNameById))
                .collect(Collectors.groupingBy(
                        ArtAlbumRead::getAlbumId,
                        Collectors.mapping(link -> artistNameOf(link, artistNameById), Collectors.toSet()))
                );

        albums.forEach(album -> album.setArtistNames(
                artistNamesByAlbum.getOrDefault(album.getId(), Set.of())));
        return albums;
    }

    @Override
    @Cacheable("album-search")
    public PageResponseDTO<AlbumShortResponseDTO> searchAlbums(AlbumSearchFiltersDTO filters, String artistName,
                                                               Integer pageNumber, Integer pageSize) {
        if (pageNumber == null || pageNumber < 1)
            throw new BadRequestException("pageNumber must be greater than or equal to 1.", CommonErrorReason.INVALID_PAGINATION_PARAMETER);
        if (pageSize == null || pageSize < 1)
            throw new BadRequestException("pageSize must be greater than or equal to 1.", CommonErrorReason.INVALID_PAGINATION_PARAMETER);
        pageSize = pageSize > maxPageSize ? maxPageSize : pageSize;

        Specification<AlbumRead> spec = buildSpecification(filters, artistName);
        Page<AlbumRead> results = albumRepository.findAll(spec, PageRequest.of(pageNumber - 1, pageSize));

        List<AlbumShortResponseDTO> content =  enrichAlbumShort(
                results.stream()
                    .map((albumMapper::toShortResponse))
                    .toList()
        );

        return PageResponseDTO.<AlbumShortResponseDTO>builder()
                .content(content)
                .currentPage(pageNumber)
                .totalPages(results.getTotalPages())
                .totalElements(results.getTotalElements())
                .pageSize(pageSize)
                .build();
    }

    @Override
    public PageResponseDTO<AlbumShortResponseDTO> searchOwnAlbums(AlbumSearchFiltersDTO filters, Integer pageNumber, Integer pageSize) {
        if (pageNumber == null || pageNumber < 1)
            throw new BadRequestException("pageNumber must be greater than or equal to 1.", CommonErrorReason.INVALID_PAGINATION_PARAMETER);
        if (pageSize == null || pageSize < 1)
            throw new BadRequestException("pageSize must be greater than or equal to 1.", CommonErrorReason.INVALID_PAGINATION_PARAMETER);
        pageSize = pageSize > maxPageSize ? maxPageSize : pageSize;

        currentCaller.requireUser();
        UUID artistId = accessGuard.requireArtist();

        Specification<AlbumRead> spec = buildSpecification(filters, artistId);
        Page<AlbumRead> results = albumRepository.findAll(spec, PageRequest.of(pageNumber - 1, pageSize));

        List<AlbumShortResponseDTO> content = enrichAlbumShort(
                results.stream()
                    .map((albumMapper::toShortResponse))
                    .toList()
        );

        return PageResponseDTO.<AlbumShortResponseDTO>builder()
                .content(content)
                .currentPage(pageNumber)
                .totalPages(results.getTotalPages())
                .totalElements(results.getTotalElements())
                .pageSize(pageSize)
                .build();
    }
}
