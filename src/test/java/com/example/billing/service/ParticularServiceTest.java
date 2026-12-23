package com.example.billing.service;

import com.example.billing.model.Particular;
import com.example.billing.repository.ParticularRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ParticularServiceTest {

    @Mock
    private ParticularRepository particularRepository;
    @InjectMocks
    private ParticularService particularService;

    private static Particular item(String name, String amount) {
        return new Particular(name, amount == null ? null : new BigDecimal(amount));
    }

    @Test
    void savesFilledRowsAndSkipsBlankOnes() {
        Particular bread = item(" Bread ", "20");

        particularService.saveAll(List.of(bread, new Particular()), List.of(7L));

        verify(particularRepository).deleteAllById(List.of(7L));
        verify(particularRepository).saveAll(List.of(bread));
    }

    @Test
    void savesNothingWhenARowIsInvalid() {
        for (List<Particular> rows : List.of(
                List.of(item("", "5")),
                List.of(item("Bread", null)),
                List.of(item("Bread", "-1")),
                List.of(item("Bread", "5"), item("bread ", "6")))) {
            assertThrows(InvalidParticularException.class, () -> particularService.saveAll(rows, List.of(7L)));
        }
        verify(particularRepository, never()).saveAll(any());
        verify(particularRepository, never()).deleteAllById(any());
    }
}
