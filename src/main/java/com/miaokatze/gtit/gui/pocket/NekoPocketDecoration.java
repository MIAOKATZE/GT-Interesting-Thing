// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtit.gui.pocket;

import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.widget.ParentWidget;

/**
 * 面板的 C2 <b>装饰层</b>（铜包角 + 铆钉 + 布纹底 + 木框铜线）。
 * <p>
 * <b>必须是面板的第一个 child</b>（{@link NekoPocketPanel#assemble()} 里排第一）：MUI2 按
 * child 顺序绘制，装饰排最底才不会盖住槽位与文本。本层<b>不接受任何点击</b>
 * （纯 {@code ParentWidget}，没有 {@code Interactable} ⇒ 不会把点击吃掉，
 * 也就不会出现"ButtonWidget 返 false 仍 ACCEPT 而穿透到下层槽"那一族老问题）。
 * <p>
 * <b>四类贴法的分工</b>（契约见 {@code plan/assest/pocket-ui-mockups-2.html} 第 355–366 行，
 * 名称与尺寸一律经 {@link PocketGuiTextures} 单源取，本文件不写路径也不写字面尺寸）：
 * <ul>
 * <li>{@code cloth}（32×32）：<b>平铺</b>铺满整块面板（一张小图铺满
 * {@code NekoPocketPanel.WIDTH × HEIGHT}，★本文件不写字面面板宽，省内存）；</li>
 * <li>{@code panel}（64×64，N=10）：<b>9-slice</b> 拉伸成木框 + 内圈铜线（面板远大于 2N+1 ⇒ 安全）；</li>
 * <li>{@code corner}（14×14）：★<b>非 9-slice ⇒ 1:1 贴</b>四角各一次，不得拉伸；</li>
 * <li>{@code rivet}（6×6）：★同样 1:1，<b>同一个图标多点位复用</b>（铆钉落两条列分隔缝的两端）。</li>
 * </ul>
 * <b>缺图即退化，不崩</b>：{@code UITexture} 指向未落地的资源时该处只画空 ⇒
 * 本层可以先于贴图存在而上线（兄弟片 {@code zcw-drawer} 在写
 * {@code src/main/resources/assets/gtit/textures/gui/pocket/**}），
 * 零贴图的退化形态就是提案里那句"只剩黄褐底 + 铜色描边"。
 */
final class NekoPocketDecoration {

    /** 面板主区高（三段之外还要给底部带与外边距，全部由面板常量派生）。 */
    private static final int MAIN_HEIGHT = NekoPocketStorageColumn.HEIGHT;
    /** 铆钉边长（单源取契约表里的原生尺寸；几何不读贴图类）。 */
    private static final int RIVET = PocketGuiTextureContract.widthOf("POCKET_C2_rivet");
    /** 包角边长（同上）。 */
    private static final int CORNER = PocketGuiTextureContract.widthOf("POCKET_C2_corner");

    private NekoPocketDecoration() {}

    /** 装配装饰层（一次调用产出<b>一棵</b>子树 ⇒ 双端同树，R32）。 */
    static IWidget build() {

        final ParentWidget<?> root = new ParentWidget<>().pos(0, 0)
            .size(NekoPocketPanel.WIDTH, NekoPocketPanel.HEIGHT)
            .name("pocket_decoration");
        appendBase(root, NekoPocketPanel.WIDTH, NekoPocketPanel.HEIGHT);
        // 铆钉：两条列分隔缝（流体列|中栏、中栏|源质列）的上下两端，共 4 枚
        root.child(rivet(firstSeamX(), NekoPocketPanel.MARGIN));
        root.child(rivet(secondSeamX(), NekoPocketPanel.MARGIN));
        root.child(rivet(firstSeamX(), NekoPocketPanel.MARGIN + MAIN_HEIGHT - RIVET));
        root.child(rivet(secondSeamX(), NekoPocketPanel.MARGIN + MAIN_HEIGHT - RIVET));
        // 绳结虚线（契约里的 rope，8×8 平铺）：底部带里"背包块 / 绑定块"的分隔缝。
        // ★R81④：这条缝现在**归右段自己的账**（右段 = 绳缝 4 + 内容 108，见
        // NekoPocketBottomBand#BIND_ROPE_WIDTH），起点因此是 BIND_X 而不是旧口径的
        // {@code BIND_X − COLUMN_GAP}——后者在三段改紧挨之后会把 4px 画到背包段最后一列上
        // （那一列是真实交互槽，装饰压上去读成"格子被切了一刀"）。坐标全部派生自
        // NekoPocketPanel.WIDTH / 带段常量，★不留字面面板宽。
        root.child(
            (IWidget) PocketGuiTextures.ROPE.asWidget()
                .pos(NekoPocketBottomBand.BIND_X, NekoPocketBottomBand.Y)
                .size(NekoPocketBottomBand.BIND_ROPE_WIDTH, NekoPocketBottomBand.HEIGHT)
                .name("pocket_decoration_rope"));
        return root;
    }

    /**
     * ★R99 P1（T3 档）：次级面板的同源装饰底——与主面板<b>同一套贴图、同一条装配式</b>的
     * cloth + 木框 9-slice + 4 枚铜包角。
     * <p>
     * ★只给三件套、不给铆钉与绳缝（与主面板分叉的两条理由，取证 {@code 02-ui-style-layout.md} §6-2）：
     * 铆钉要压在列分隔缝上才读得出"铆在框上"，五块次级面板没有可压的缝（磁力面唯一的 4px
     * {@code COLUMN_GAP} 比 8px 的 rope 还窄）；绳缝的落点坐标是主面板底部带专属常量。★零参
     * {@link #build()} 与主面板调用点一字不动：本方法只<b>加</b>不改编译单元里的既有语句。
     * <p>
     * ★★R101.1（实机判不合格整改）：<b>摊平</b>成面板最前的一组<b>直接 child</b>，不再包装饰根子树。
     * 理由 = MUI2 多 child 面板的两波绘制（{@code InternalWidgetTree}：children &gt; 1 时先画各
     * 顶层 child <b>自己</b>的 background，再逐个子树画 draw/overlay 与子树内背景）——装饰根子树的
     * cloth/panel 贴图在第二波才铺出，把第一波里先画的按钮背景（R101 纯色三态底、R100 的 BUTTON
     * 贴图底）整体盖掉；按钮文字在第二波更后（child 序在装饰之后）才画所以盖得回来 ⇒ 症状恰是
     * "按钮没按钮的样式"。摊平后 cloth/panel 的 background 进第一波、按 child 序垫在按钮背景之下。
     * <p>
     * 尺寸边界：{@code PANEL} 是 N=10 的 9-slice，可画下限 2N+1 = 21×21；{@code CORNER}（14×14，1:1）
     * 同轴两枚不重叠要求盒 ≥ 28×28 —— 五面现值 200×154 … 236×294 全部满足（取证 §6-2）。
     */
    static void appendTo(ModularPanel panel, int width, int height) {
        panel.child(clothLayer(width, height));
        panel.child(panelLayer(width, height));
        // 铜包角：四角各一枚，1:1（左上/右上/左下/右下）
        panel.child(corner(0, 0));
        panel.child(corner(width - CORNER, 0));
        panel.child(corner(0, height - CORNER));
        panel.child(corner(width - CORNER, height - CORNER));
    }

    /** cloth 平铺底（★面板宽高由调用方给，本件不写字面面板尺寸）。 */
    private static IWidget clothLayer(int width, int height) {
        return (IWidget) new ParentWidget<>().pos(0, 0)
            .size(width, height)
            .name("pocket_decoration_cloth")
            .background(PocketGuiTextures.CLOTH);
    }

    /** 木框 9-slice + 内圈铜线层。 */
    private static IWidget panelLayer(int width, int height) {
        return (IWidget) new ParentWidget<>().pos(0, 0)
            .size(width, height)
            .name("pocket_decoration_panel")
            .background(PocketGuiTextures.PANEL);
    }

    /**
     * cloth + panel + 4 包角的公共底件（★零参 {@link #build()} 主面板入口专用；主面板的所有
     * 交互件都长在更深一层子树里（列/底部带），不受"装饰根子树两波绘制"的盖底问题影响，形状不动）。
     */
    private static void appendBase(ParentWidget<?> root, int width, int height) {
        root.child(clothLayer(width, height));
        root.child(panelLayer(width, height));
        // 铜包角：四角各一枚，1:1（左上/右上/左下/右下）
        root.child(corner(0, 0));
        root.child(corner(width - CORNER, 0));
        root.child(corner(0, height - CORNER));
        root.child(corner(width - CORNER, height - CORNER));
    }

    /** 第一条列分隔缝的左边界（流体列右侧）。 */
    private static int firstSeamX() {
        return seamCenter(NekoPocketLeftColumn.X + NekoPocketLeftColumn.WIDTH);
    }

    /** 第二条列分隔缝的左边界（中栏右侧）。 */
    private static int secondSeamX() {
        return seamCenter(NekoPocketStorageColumn.X + NekoPocketStorageColumn.WIDTH);
    }

    /**
     * 铆钉 x：让 6px 的圆点<b>居中</b>落在 4px 的缝上（左右各溢出 1px，是刻意的——
     * 缝宽小于钉宽时"贴边"会读成"贴歪"，居中才有铆在框上的感觉）。
     */
    private static int seamCenter(int seamLeft) {
        return seamLeft + (NekoPocketPanel.COLUMN_GAP - RIVET) / 2;
    }

    private static IWidget corner(int x, int y) {
        return (IWidget) PocketGuiTextures.CORNER.asWidget()
            .pos(x, y)
            .size(CORNER, CORNER)
            .name("pocket_decoration_corner");
    }

    private static IWidget rivet(int x, int y) {
        return (IWidget) PocketGuiTextures.RIVET.asWidget()
            .pos(x, y)
            .size(RIVET, RIVET)
            .name("pocket_decoration_rivet");
    }
}
