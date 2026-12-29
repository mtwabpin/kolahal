// @ts-check
import { defineConfig } from 'astro/config';
import starlight from '@astrojs/starlight';
import { satteri } from '@astrojs/markdown-satteri';
import { labTag } from './src/lib/lab-tag.mjs';
import { canvaskit } from './src/tools/canvaskit.mjs';
import { PLAY_PUBLIC } from './src/release.ts';

// Where the site is published. For a fork, change these two values (or set the env vars):
//   SITE  https://<github-user>.github.io
//   BASE  /<repository-name>        (use '/' for a custom domain or a <user>.github.io repo)
const SITE = process.env.DOCS_SITE ?? 'https://mtwabpin.github.io';
const BASE = process.env.DOCS_BASE ?? '/kolahal';
const REPO = 'https://github.com/mtwabpin/kolahal';
// The community's Discord server: questions, ideas and help.
const DISCORD = 'https://discord.gg/3D25w6gXR5';

/**
 * Pages link to each other site-absolute (`/reference/commands/`); this adds the base path at
 * build time. Relative links would break whenever a page is opened without its trailing slash.
 */
function withBase(path) {
	const base = BASE.replace(/\/$/, '');
	if (!path.startsWith('/') || path.startsWith('//') || path === base || path.startsWith(base + '/')) return path;
	return base + path;
}
/** Whether a link leaves the site: an address on another host, or outside the base on this one. */
function leavesSite(href) {
	if (!/^https?:\/\//.test(href)) return false;
	const here = SITE.replace(/\/$/, '') + BASE.replace(/\/$/, '');
	return href !== here && !href.startsWith(here + '/') && !href.startsWith(here + '#');
}
/**
 * Sätteri (Astro's Markdown processor) hast plugin: runs on every Markdown / MDX link. It adds the
 * base to site-absolute links, and opens links that leave the site in a new tab (src/links.ts).
 */
const baseLinks = {
	name: 'base-links',
	element: {
		filter: ['a'],
		visit(node, ctx) {
			const href = node.properties?.href;
			if (typeof href !== 'string') return;
			if (withBase(href) !== href) ctx.setProperty(node, 'href', withBase(href));
			if (leavesSite(href)) {
				ctx.setProperty(node, 'target', '_blank');
				ctx.setProperty(node, 'rel', 'noopener');
			}
		},
	},
};

export default defineConfig({
	site: SITE,
	base: BASE,
	// The components' scoped styles keep the specificity of the class alone, which site.css and the
	// components' rules are written for. Starlight set this itself until 0.43.
	scopedStyleStrategy: 'where',
	// Once Kolahal is public on Google Play (release.ts), the closed test's page is gone: its address, linked
	// from old posts and elsewhere, opens the install page.
	redirects: PLAY_PUBLIC ? { '/getting-started/play-testing/': withBase('/getting-started/install/') } : {},
	markdown: { processor: satteri({ hastPlugins: [labTag, baseLinks] }) },
	integrations: [
		canvaskit(),
		starlight({
			title: 'Kolahal',
			description: 'A touch optimized terminal style launcher for Android, extensible with plugins and shaders. Plugins and widgets in Lua 5.4 or JavaScript, and work profile support.',
			logo: { src: './src/assets/logo.svg', replacesTitle: false },
			favicon: '/favicon.svg',
			// Every page names the blog's feed (src/pages/blog/rss.xml.js), so a feed reader finds it from any address.
			head: [
				{
					tag: 'link',
					attrs: { rel: 'alternate', type: 'application/rss+xml', title: 'Kolahal blog', href: withBase('/blog/rss.xml') },
				},
			],
			social: [
				{ icon: 'github', label: 'GitHub', href: REPO },
				{ icon: 'discord', label: 'Discord', href: DISCORD },
			],
			editLink: { baseUrl: `${REPO}/edit/master/site/` },
			// Each page says when its file last changed, from git: the Website run checks out the whole history for it.
			lastUpdated: true,
			customCss: [
				'@fontsource-variable/bricolage-grotesque/index.css',
				'@fontsource-variable/instrument-sans/index.css',
				'@fontsource/jetbrains-mono/400.css',
				'@fontsource/jetbrains-mono/600.css',
				'@fontsource/jetbrains-mono/700.css',
				'./src/styles/tokens.css',
				'./src/styles/site.css',
			],
			// Matches the install page's description to the site's state, and marks Lab's sections in "On this page" (src/routeData.ts).
			routeMiddleware: './src/routeData.ts',
			components: {
				Banner: './src/components/Banner.astro',
				EditLink: './src/components/EditLink.astro',
				Hero: './src/components/Hero.astro',
				PageTitle: './src/components/PageTitle.astro',
				SocialIcons: './src/components/SocialIcons.astro',
			},
			expressiveCode: {
				// One dark theme in both site themes: code blocks are dark on --s-code either way.
				themes: ['github-dark-dimmed'],
				// Plain frames: no terminal window, no dots. A block's title is its small label.
				defaultProps: { frame: 'code' },
				styleOverrides: {
					borderRadius: 'var(--s-radius-m)',
					borderColor: 'transparent',
					codeBackground: 'var(--s-code)',
					codeForeground: 'var(--s-on-code)',
					codeFontFamily: 'var(--s-font-mono)',
					codeFontSize: '0.90625rem',
					codeLineHeight: '1.6',
					codePaddingBlock: '1rem',
					codePaddingInline: '1.125rem',
					uiFontFamily: 'var(--s-font-text)',
					uiFontSize: '0.8125rem',
					uiFontWeight: '600',
					focusBorder: 'var(--s-link)',
					scrollbarThumbColor: 'var(--s-code-rule)',
					scrollbarThumbHoverColor: 'var(--s-code-label)',
					// Lines a step changed ({3-5} after the language), in the block's own colors.
					textMarkers: {
						markBackground: 'color-mix(in srgb, var(--s-code-label) 20%, transparent)',
						markBorderColor: 'var(--s-code-label)',
					},
					frames: {
						frameBoxShadowCssValue: 'none',
						editorBackground: 'var(--s-code)',
						editorTabBarBackground: 'var(--s-code)',
						editorTabBarBorderColor: 'transparent',
						editorTabBarBorderBottomColor: 'transparent',
						editorTabBorderRadius: '0',
						editorTabsMarginInlineStart: '0',
						editorTabsMarginBlockStart: '0',
						editorActiveTabBackground: 'var(--s-code)',
						editorActiveTabForeground: 'var(--s-code-label)',
						editorActiveTabBorderColor: 'transparent',
						editorActiveTabIndicatorHeight: '0',
						editorActiveTabIndicatorTopColor: 'transparent',
						editorActiveTabIndicatorBottomColor: 'transparent',
						terminalBackground: 'var(--s-code)',
						terminalTitlebarBackground: 'var(--s-code)',
						terminalTitlebarForeground: 'var(--s-code-label)',
						terminalTitlebarBorderBottomColor: 'var(--s-code-rule)',
						terminalTitlebarDotsOpacity: '0',
						// The copy button: quiet, in the label's color.
						inlineButtonForeground: 'var(--s-code-label)',
						inlineButtonBorder: 'var(--s-code-rule)',
						inlineButtonBorderOpacity: '1',
						inlineButtonBackground: 'var(--s-code-rule)',
						tooltipSuccessBackground: 'var(--s-wash)',
						tooltipSuccessForeground: 'var(--s-ink)',
					},
				},
			},
			sidebar: [
				{
					label: 'Getting started',
					items: [
						{ slug: 'getting-started/install' },
						...(PLAY_PUBLIC ? [] : [{ slug: 'getting-started/play-testing' }]),
						{ slug: 'tour', label: 'Tour' },
						{ slug: 'getting-started/setup' },
						{ slug: 'getting-started/parts' },
						{ slug: 'getting-started/basics' },
						{ slug: 'getting-started/gallery' },
					],
				},
				{
					label: 'Guides',
					items: [
						{ slug: 'guides/apps' },
						{ slug: 'guides/notifications' },
						{ slug: 'guides/media-and-controls' },
						{ slug: 'guides/feeds' },
						{ slug: 'guides/people' },
						{ slug: 'guides/productivity' },
						{ slug: 'guides/two-factor-codes' },
						{ slug: 'guides/text-editor' },
						{ slug: 'guides/web-and-calculator' },
						{ slug: 'guides/termux' },
						{ slug: 'guides/widgets' },
						{ slug: 'guides/assistant' },
						{ slug: 'guides/rules' },
						{ slug: 'guides/gestures' },
						{ slug: 'guides/themes-and-settings' },
						{ slug: 'guides/backup' },
						{ slug: 'guides/profiles' },
					],
				},
				{
					label: 'Plugins',
					items: [
						{ slug: 'scripting/overview' },
						{ slug: 'scripting/first-plugin' },
						{ slug: 'scripting/recipes' },
						{ slug: 'scripting/api' },
						{ slug: 'scripting/forms' },
						{ slug: 'scripting/library' },
						{ slug: 'scripting/examples' },
						{ slug: 'scripting/editor' },
						{ slug: 'scripting/pictures' },
						{ slug: 'shaders' },
						{ slug: 'scripting/first-shader' },
						{ slug: 'scripting/shaders' },
					],
				},
				{
					label: 'Tools',
					items: [{ slug: 'tools/shader-preview' }, { slug: 'tools/script-check' }],
				},
				{
					label: 'Reference',
					items: [
						{ slug: 'reference/commands' },
						{ slug: 'reference/config' },
						{ slug: 'reference/lab' },
						{ slug: 'reference/privacy' },
						{ slug: 'reference/security' },
						{ slug: 'reference/faq' },
					],
				},
				{
					label: 'Blog',
					// The feed stays last; Starlight adds the base to the link.
					items: [{ slug: 'blog/merry-christmas' }, { slug: 'blog/0-5-38' }, { slug: 'blog/kolahal-on-google-play' }, { slug: 'blog/how-usage-counts' }, { slug: 'blog/0-5-17' }, { label: 'RSS feed', link: '/blog/rss.xml' }],
				},
			],
		}),
	],
});
