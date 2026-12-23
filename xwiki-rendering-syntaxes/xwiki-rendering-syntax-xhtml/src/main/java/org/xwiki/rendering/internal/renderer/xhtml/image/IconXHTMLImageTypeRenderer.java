/*
 * See the NOTICE file distributed with this work for additional
 * information regarding copyright ownership.
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 2.1 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */
package org.xwiki.rendering.internal.renderer.xhtml.image;

import java.util.LinkedHashMap;
import java.util.Map;

import javax.inject.Inject;
import javax.inject.Named;

import org.apache.commons.lang3.StringUtils;
import org.xwiki.component.annotation.Component;
import org.xwiki.component.annotation.InstantiationStrategy;
import org.xwiki.component.descriptor.ComponentInstantiationStrategy;
import org.xwiki.component.manager.ComponentLookupException;
import org.xwiki.rendering.block.Block;
import org.xwiki.rendering.block.ImageBlock;
import org.xwiki.rendering.internal.renderer.xhtml.XHTMLChainingRenderer;
import org.xwiki.rendering.listener.reference.ResourceReference;
import org.xwiki.rendering.listener.reference.ResourceType;
import org.xwiki.rendering.renderer.BlockRenderer;
import org.xwiki.rendering.renderer.printer.DefaultWikiPrinter;
import org.xwiki.rendering.util.IconProvider;

/**
 * Handle XHTML rendering for icon images.
 * <p>
 * Since 19.0.0RC1, the icon is resolved through the {@link IconProvider}, so that it follows the icon theme in use:
 * <ul>
 * <li>when the {@link IconProvider} only provides the icon image itself (which is the case of the default
 * implementation, or when the icon theme doesn't know the icon), the icon is rendered as an {@code img} element, as
 * before;</li>
 * <li>when it provides another image (e.g. an image of the icon theme), this image is rendered as an {@code img}
 * element, with the parameters of the icon image;</li>
 * <li>otherwise (e.g. a font icon), the provided icon is rendered inside a {@code span} element holding the parameters
 * of the icon image.</li>
 * </ul>
 *
 * @version $Id$
 * @since 5.4RC1
 */
@Component
@Named("icon")
@InstantiationStrategy(ComponentInstantiationStrategy.PER_LOOKUP)
public class IconXHTMLImageTypeRenderer extends AttachmentXHTMLImageTypeRenderer
{
    private static final String XHTML_SYNTAX = "xhtml/1.0";

    private static final String ROLE = "role";

    private static final String ARIA_LABEL = "aria-label";

    private static final String FREESTANDING_CLASS = "wikimodel-freestanding";

    @Inject
    private IconProvider iconProvider;

    @Override
    public void onImage(ResourceReference reference, boolean freestanding, String id, Map<String, String> parameters)
    {
        Block iconBlock = this.iconProvider.get(reference.getReference());
        if (iconBlock == null || isIconImage(iconBlock)) {
            // No themed version of this icon: render it as an image.
            super.onImage(reference, freestanding, id, parameters);
        } else if (iconBlock instanceof ImageBlock imageBlock) {
            renderImage(imageBlock, freestanding, id, parameters);
        } else {
            String iconContent = renderBlock(iconBlock);
            if (iconContent == null) {
                super.onImage(reference, freestanding, id, parameters);
            } else {
                getXHTMLWikiPrinter().printXMLStartElement(SPAN,
                    computeWrapperAttributes(freestanding, id, parameters));
                getXHTMLWikiPrinter().printRaw(iconContent);
                getXHTMLWikiPrinter().printXMLEndElement(SPAN);
            }
        }
    }

    /**
     * Render the image provided for the icon as an {@code img} element, directly, so that it gets the parameters
     * (alternative text, title...) of the icon image.
     */
    private void renderImage(ImageBlock imageBlock, boolean freestanding, String id, Map<String, String> parameters)
    {
        Map<String, String> imageParameters = new LinkedHashMap<>(imageBlock.getParameters());
        imageParameters.putAll(parameters);
        // Icons are decorative by default, as for the icon image.
        imageParameters.putIfAbsent(XHTMLImageRenderer.ALTERNATE, "");

        XHTMLImageTypeRenderer imageTypeRenderer = getImageTypeRenderer(imageBlock.getReference());
        imageTypeRenderer.setXHTMLWikiPrinter(getXHTMLWikiPrinter());
        imageTypeRenderer.onImage(imageBlock.getReference(), freestanding, id, imageParameters);
    }

    private XHTMLImageTypeRenderer getImageTypeRenderer(ResourceReference reference)
    {
        try {
            return this.componentManager.getInstance(XHTMLImageTypeRenderer.class, reference.getType().getScheme());
        } catch (ComponentLookupException e) {
            // There's no specific XHTML Image Type Renderer for the passed image type, use the default renderer.
            try {
                return this.componentManager.getInstance(XHTMLImageTypeRenderer.class);
            } catch (ComponentLookupException e2) {
                throw new RuntimeException("Failed to find the default XHTML image type renderer", e2);
            }
        }
    }

    /**
     * @param iconBlock the icon to render
     * @return the XHTML of the icon, or {@code null} if it contains the icon image itself (rendering it here would
     *     call this renderer again, endlessly)
     */
    private String renderBlock(Block iconBlock)
    {
        if (iconBlock.getFirstBlock(IconXHTMLImageTypeRenderer::isIconImage, Block.Axes.DESCENDANT_OR_SELF) != null) {
            return null;
        }

        try {
            BlockRenderer blockRenderer = this.componentManager.getInstance(BlockRenderer.class, XHTML_SYNTAX);
            DefaultWikiPrinter printer = new DefaultWikiPrinter();
            blockRenderer.render(iconBlock, printer);
            return printer.toString();
        } catch (ComponentLookupException e) {
            return null;
        }
    }

    private static boolean isIconImage(Block block)
    {
        return block instanceof ImageBlock imageBlock
            && ResourceType.ICON.equals(imageBlock.getReference().getType());
    }

    /**
     * The icon of the theme is wrapped in a {@code span} carrying the image parameters, so that the alternative text
     * and the other parameters (id, class, title...) set on the image still apply.
     */
    private Map<String, String> computeWrapperAttributes(boolean freestanding, String id,
        Map<String, String> parameters)
    {
        Map<String, String> attributes = new LinkedHashMap<>();

        // Same as for the img element.
        if (freestanding) {
            attributes.put(CLASS, FREESTANDING_CLASS);
        }

        attributes.putAll(parameters);

        // The alt attribute is not valid on a span: expose the alternative text set on the image as the accessible
        // name of the icon instead. Without it, the icon is decorative, as the icon provided by the icon theme.
        String alternative = attributes.remove(XHTMLImageRenderer.ALTERNATE);
        if (StringUtils.isNotEmpty(alternative)) {
            attributes.put(ROLE, "img");
            attributes.put(ARIA_LABEL, alternative);
        }

        if (StringUtils.isNotBlank(id) && !attributes.containsKey(ID)) {
            attributes.put(ID, id);
            attributes.computeIfPresent(CLASS,
                (key, value) -> value.trim() + " " + XHTMLChainingRenderer.GENERATEDIDCLASS);
            attributes.putIfAbsent(CLASS, XHTMLChainingRenderer.GENERATEDIDCLASS);
        }

        return attributes;
    }
}
