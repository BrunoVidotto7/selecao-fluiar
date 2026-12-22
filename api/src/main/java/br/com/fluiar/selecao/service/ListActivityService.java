package br.com.fluiar.selecao.service;

import br.com.fluiar.selecao.model.ShoppingList;
import br.com.fluiar.selecao.repository.ListActivityRepository;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ListActivityService {
    private final ListActivityRepository activities;
    private final Clock clock;
    public ListActivityService(ListActivityRepository activities, Clock clock) {
        this.activities = activities;
        this.clock = clock;
    }

    @Transactional
    public void record(UUID listId) { activities.record(listId, clock.instant()); }

    /** A person changed the list's rooms or products: the list gets a new updatedAt and the change counts as activity. */
    @Transactional
    public void recordHumanChange(ShoppingList list) {
        list.touch();
        record(list.getId());
    }
}
