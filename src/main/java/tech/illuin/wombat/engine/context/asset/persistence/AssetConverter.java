package tech.illuin.wombat.engine.context.asset.persistence;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import tech.illuin.wombat.core.asset.Asset;

@Converter
@ApplicationScoped
public class AssetConverter implements AttributeConverter<Asset, String>
{
    @Inject JsonMapper mapper;

    public AssetConverter() {}

    public AssetConverter(JsonMapper mapper)
    {
        this.mapper = mapper;
    }

    @Override
    public String convertToDatabaseColumn(Asset attribute)
    {
        try {
            if (attribute == null)
                return null;
            return this.mapper.writeValueAsString(attribute);
        }
        catch (JacksonException e) {
            throw new IllegalStateException("Failed to serialize asset data", e);
        }
    }

    @Override
    public Asset convertToEntityAttribute(String dbData)
    {
        try {
            if (dbData == null || dbData.isBlank())
                return null;
            return this.mapper.readValue(dbData, Asset.class);
        }
        catch (JacksonException e) {
            throw new IllegalStateException("Failed to deserialize asset data: " + dbData, e);
        }
    }
}
