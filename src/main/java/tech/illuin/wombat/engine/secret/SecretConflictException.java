package tech.illuin.wombat.engine.secret;

public class SecretConflictException extends RuntimeException
{
    public SecretConflictException(String key)
    {
        super("Secret " + key + " already exists");
    }
}
