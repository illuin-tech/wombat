package tech.illuin.wombat.engine.secret;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InvalidatingSecretWriterTest
{
    @Test
    void putInvalidatesTheKey()
    {
        SecretManager delegate = mock(SecretManager.class);
        CachedSecretResolver cache = mock(CachedSecretResolver.class);

        new InvalidatingSecretWriter(delegate, cache).putSecret("token", "value");

        verify(delegate).putSecret("token", "value");
        verify(cache).invalidate("token");
    }

    @Test
    void createInvalidatesTheKeyEvenWhenItIsTaken()
    {
        SecretManager delegate = mock(SecretManager.class);
        CachedSecretResolver cache = mock(CachedSecretResolver.class);
        doThrow(new SecretConflictException("taken")).when(delegate).createSecret("taken", "value");
        InvalidatingSecretWriter writer = new InvalidatingSecretWriter(delegate, cache);

        writer.createSecret("token", "value");
        assertThrows(SecretConflictException.class, () -> writer.createSecret("taken", "value"));

        verify(delegate).createSecret("token", "value");
        verify(cache).invalidate("token");
        verify(cache).invalidate("taken");
    }

    @Test
    void deleteInvalidatesTheKeyWhateverItReturns()
    {
        SecretManager delegate = mock(SecretManager.class);
        CachedSecretResolver cache = mock(CachedSecretResolver.class);
        when(delegate.deleteSecret("present")).thenReturn(true);
        InvalidatingSecretWriter writer = new InvalidatingSecretWriter(delegate, cache);

        assertTrue(writer.deleteSecret("present"));
        assertFalse(writer.deleteSecret("absent"));
        verify(cache).invalidate("present");
        verify(cache).invalidate("absent");
    }

    @Test
    void failedWriteStillInvalidatesTheKey()
    {
        SecretManager delegate = mock(SecretManager.class);
        CachedSecretResolver cache = mock(CachedSecretResolver.class);
        doThrow(new IllegalStateException("timed out")).when(delegate).putSecret("token", "value");
        InvalidatingSecretWriter writer = new InvalidatingSecretWriter(delegate, cache);

        assertThrows(IllegalStateException.class, () -> writer.putSecret("token", "value"));
        verify(cache).invalidate("token");
    }

    @Test
    void listingPassesThroughWithoutInvalidating()
    {
        SecretManager delegate = mock(SecretManager.class);
        CachedSecretResolver cache = mock(CachedSecretResolver.class);
        when(delegate.listSecrets()).thenReturn(List.of());

        assertEquals(List.of(), new InvalidatingSecretWriter(delegate, cache).listSecrets());
        verify(cache, never()).invalidate(any());
    }
}
