package com.quantora.backend.reflect.service;

import com.quantora.backend.instrument.InstrumentSymbols;
import com.quantora.backend.reflect.dto.ThesisDraftResponse;
import com.quantora.backend.reflect.entity.ThesisDraft;
import com.quantora.backend.reflect.repository.ThesisDraftRepository;
import com.quantora.backend.user.entity.User;
import com.quantora.backend.user.service.ActiveUsers;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
public class ThesisDraftService {

    private final ThesisDraftRepository draftRepository;
    private final ActiveUsers activeUsers;

    public ThesisDraftService(ThesisDraftRepository draftRepository, ActiveUsers activeUsers) {
        this.draftRepository = draftRepository;
        this.activeUsers = activeUsers;
    }

    @Transactional(readOnly = true)
    public Optional<ThesisDraftResponse> get(Long userId, String rawSymbol) {
        activeUsers.require(userId);
        return draftRepository.findByUserIdAndSymbol(userId, InstrumentSymbols.normalize(rawSymbol))
                .map(ThesisDraftResponse::from);
    }

    /**
     * Not {@code @Transactional}, like {@code WatchlistService.add}: two autosaves racing on
     * the first insert must fail in their own transaction before the loser updates the row.
     */
    public ThesisDraftResponse save(Long userId, String rawSymbol, String content) {
        User user = activeUsers.require(userId);
        String symbol = InstrumentSymbols.normalize(rawSymbol);
        Optional<ThesisDraft> existing = draftRepository.findByUserIdAndSymbol(userId, symbol);
        if (existing.isPresent()) {
            return overwrite(existing.get(), content);
        }
        try {
            ThesisDraft created = ThesisDraft.builder().user(user).symbol(symbol).content(content).build();
            return ThesisDraftResponse.from(draftRepository.saveAndFlush(created));
        } catch (DataIntegrityViolationException raced) {
            return draftRepository.findByUserIdAndSymbol(userId, symbol)
                    .map(draft -> overwrite(draft, content))
                    .orElseThrow(() -> raced);
        }
    }

    @Transactional
    public void discard(Long userId, String rawSymbol) {
        activeUsers.require(userId);
        draftRepository.deleteByUserIdAndSymbol(userId, InstrumentSymbols.normalize(rawSymbol));
    }

    private ThesisDraftResponse overwrite(ThesisDraft draft, String content) {
        draft.setContent(content);
        return ThesisDraftResponse.from(draftRepository.saveAndFlush(draft));
    }
}
