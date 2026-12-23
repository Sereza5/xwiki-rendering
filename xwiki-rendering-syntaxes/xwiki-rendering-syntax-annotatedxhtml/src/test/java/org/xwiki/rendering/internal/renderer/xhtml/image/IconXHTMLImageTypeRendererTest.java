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

import java.io.StringReader;
import java.util.List;
import java.util.Map;

import javax.inject.Inject;
import javax.inject.Named;

import org.junit.jupiter.api.Test;
import org.xwiki.rendering.block.Block;
import org.xwiki.rendering.block.FormatBlock;
import org.xwiki.rendering.block.ImageBlock;
import org.xwiki.rendering.block.ParagraphBlock;
import org.xwiki.rendering.block.RawBlock;
import org.xwiki.rendering.block.WordBlock;
import org.xwiki.rendering.block.XDOM;
import org.xwiki.rendering.internal.util.DefaultIconProvider;
import org.xwiki.rendering.listener.Format;
import org.xwiki.rendering.listener.reference.ResourceReference;
import org.xwiki.rendering.listener.reference.ResourceType;
import org.xwiki.rendering.parser.Parser;
import org.xwiki.rendering.renderer.BlockRenderer;
import org.xwiki.rendering.renderer.printer.DefaultWikiPrinter;
import org.xwiki.rendering.syntax.Syntax;
import org.xwiki.rendering.util.IconProvider;
import org.xwiki.test.annotation.AllComponents;
import org.xwiki.test.junit5.mockito.ComponentTest;
import org.xwiki.test.junit5.mockito.MockComponent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link IconXHTMLImageTypeRenderer}: the XHTML rendering of icon images and its round trip through
 * annotated XHTML, as done by the WYSIWYG editor.
 *
 * @version $Id$
 */
@ComponentTest
@AllComponents(excludes = DefaultIconProvider.class)
class IconXHTMLImageTypeRendererTest
{
    private static final String THEME_ICON = "<span class=\"fa fa-check\" aria-hidden=\"true\">\u2713</span>";

    private static final String THEME_IMAGE = "https://example.org/accept.svg";

    private static final Map<String, String> NO_PARAMETERS = Map.of();

    private static final Map<String, String> ALT = Map.of("alt", "Done");

    @MockComponent
    private IconProvider iconProvider;

    @Inject
    @Named("xhtml/1.0")
    private BlockRenderer xhtmlRenderer;

    @Inject
    @Named("annotatedxhtml/1.0")
    private BlockRenderer annotatedRenderer;

    @Inject
    @Named("xhtml/1.0")
    private Parser parser;

    private static String render(BlockRenderer renderer, Block block)
    {
        DefaultWikiPrinter printer = new DefaultWikiPrinter();
        renderer.render(block, printer);
        return printer.toString();
    }

    /**
     * Verify the XHTML rendering of the icon, and that it comes back with the expected parameters when its annotated
     * XHTML rendering is parsed back.
     */
    private void assertIcon(String expectedXHTML, Map<String, String> expectedParameters, boolean freestanding,
        Map<String, String> parameters) throws Exception
    {
        ImageBlock icon = new ImageBlock(new ResourceReference("accept", ResourceType.ICON), freestanding, parameters);
        assertEquals(expectedXHTML, render(this.xhtmlRenderer, icon));

        String annotatedXHTML = render(this.annotatedRenderer,
            new XDOM(List.of(new ParagraphBlock(List.of(new WordBlock("a"), icon, new WordBlock("b"))))));
        List<Block> parsed = this.parser.parse(new StringReader("<html><body>" + annotatedXHTML + "</body></html>"))
            .getChildren().get(0).getChildren();
        // The content rendered for the icon must not leak in the parsed content.
        assertEquals(3, parsed.size(), parsed.toString());
        ImageBlock image = assertInstanceOf(ImageBlock.class, parsed.get(1));
        assertEquals(icon.getReference(), image.getReference());
        assertEquals(freestanding, image.isFreeStandingURI());
        assertEquals(expectedParameters, image.getParameters());
    }

    private void assertIcon(String expectedXHTML, Map<String, String> parameters) throws Exception
    {
        assertIcon(expectedXHTML, parameters, false, parameters);
    }

    @Test
    void themeIcon() throws Exception
    {
        when(this.iconProvider.get("accept"))
            .thenReturn(new FormatBlock(List.of(new RawBlock(THEME_ICON, Syntax.HTML_5_0)), Format.NONE));

        // Icons are decorative by default: an empty alternative text is the default one.
        assertIcon("<span>" + THEME_ICON + "</span>", NO_PARAMETERS);
        assertIcon("<span>" + THEME_ICON + "</span>", NO_PARAMETERS, false, Map.of("alt", ""));
        assertIcon("<span title=\"Accepted\" role=\"img\" aria-label=\"Done\">" + THEME_ICON + "</span>",
            Map.of("title", "Accepted", "alt", "Done"));
        assertIcon("<span class=\"wikimodel-freestanding\">" + THEME_ICON + "</span>", NO_PARAMETERS, true,
            NO_PARAMETERS);
    }

    @Test
    void themeImage() throws Exception
    {
        when(this.iconProvider.get("accept"))
            .thenReturn(new ImageBlock(new ResourceReference(THEME_IMAGE, ResourceType.URL), false));

        assertIcon("<img src=\"" + THEME_IMAGE + "\" alt=\"\"/>", NO_PARAMETERS);
        assertIcon("<img src=\"" + THEME_IMAGE + "\" alt=\"Done\"/>", ALT);
    }

    @Test
    void iconImage() throws Exception
    {
        // Provided by default and when the icon theme doesn't know the icon: must not loop on this renderer.
        when(this.iconProvider.get("accept")).thenReturn(new DefaultIconProvider().get("accept"));

        assertIcon("<img src=\"icon:accept\" alt=\"\"/>", NO_PARAMETERS);
        assertIcon("<img src=\"icon:accept\" alt=\"Done\"/>", ALT);
    }

    @Test
    void editedIconImage() throws Exception
    {
        // The attributes of the IMG element (e.g. modified in the WYSIWYG editor) win over the parameters saved in the
        // image comment.
        String annotatedXHTML = "<p><!--startimage:true|-|icon|-|accept|-||-|false|-|alt=\"Old\"-->"
            + "<img src=\"icon:accept\" alt=\"New\"/><!--stopimage--></p>";
        ImageBlock image = (ImageBlock) this.parser.parse(new StringReader(annotatedXHTML)).getChildren().get(0)
            .getChildren().get(0);

        assertEquals(Map.of("alt", "New"), image.getParameters());
    }
}
