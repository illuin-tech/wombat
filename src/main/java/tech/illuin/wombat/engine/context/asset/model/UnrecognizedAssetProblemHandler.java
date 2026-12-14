package tech.illuin.wombat.engine.context.asset.model;

import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.deser.DeserializationProblemHandler;
import tools.jackson.databind.jsontype.TypeIdResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tech.illuin.wombat.core.asset.Asset;

public class UnrecognizedAssetProblemHandler extends DeserializationProblemHandler
{
    private static final Logger logger = LoggerFactory.getLogger(UnrecognizedAssetProblemHandler.class);

    @Override
    public JavaType handleUnknownTypeId(DeserializationContext ctx, JavaType baseType, String subTypeId, TypeIdResolver idResolver, String failureMsg)
    {
        if (baseType != null && Asset.class.isAssignableFrom(baseType.getRawClass()))
        {
            logger.warn("Encountered unrecognized asset type '{}', falling back to UnrecognizedAsset", subTypeId);
            return ctx.constructType(UnrecognizedAsset.class);
        }
        return super.handleUnknownTypeId(ctx, baseType, subTypeId, idResolver, failureMsg);
    }
}
