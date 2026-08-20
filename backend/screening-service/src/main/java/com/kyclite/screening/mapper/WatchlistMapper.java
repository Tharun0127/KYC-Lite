package com.kyclite.screening.mapper;

import com.kyclite.screening.domain.WatchlistEntry;
import com.kyclite.screening.dto.WatchlistEntryDto;
import org.mapstruct.Mapper;

/** MapStruct generates the field copy; hand-written mapping code adds nothing here. */
@Mapper
public interface WatchlistMapper {

    WatchlistEntryDto toDto(WatchlistEntry entry);
}
