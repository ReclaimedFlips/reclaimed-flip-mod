package com.reclaimedmarket.alerts;

import com.reclaimedmarket.alerts.mixin.HoveredSlotAccessor;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.*;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import com.mojang.blaze3d.platform.InputConstants;

final class HoverCheck {
    private String heading="",detail="";
    private long until,sequence;
    private void show(String title,String status){
        heading=title; detail=status; until=System.currentTimeMillis()+6000;
    }
    static String uuid(ItemStack stack){
        var data=stack.get(DataComponents.CUSTOM_DATA);
        if(data==null)return "";
        var tag=data.copyTag();
        return ItemHistory.normalize(tag.getCompound("ExtraAttributes").orElse(tag).getStringOr("uuid",""));
    }
    static void register(KeyMapping.Category group, AlertsCore core){
        var binding=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.reclaimedmarketalerts.identity",InputConstants.KEY_U,group));
        ScreenEvents.AFTER_INIT.register((mc,screen,width,height)->{
            if(!(screen instanceof AbstractContainerScreen<?> menu))return;
            HoverCheck state=new HoverCheck();
            ScreenEvents.afterExtract(screen).register((s,g,x,y,delta)->{
                if(System.currentTimeMillis()>state.until)return;
                int w=Math.min(s.width-8,308),l=(s.width-w)/2;
                g.fill(l,3,l+w,34,0xf0091b24);
                g.fill(l,3,l+2,34,0xff6de7cf);
                g.text(mc.font,mc.font.plainSubstrByWidth(state.heading,w-14),l+7,9,0xffffd16d);
                g.text(mc.font,mc.font.plainSubstrByWidth(state.detail,w-14),l+7,21,0xffe0f6f4);
            });
            boolean[] held={false};
            ScreenKeyboardEvents.beforeKeyRelease(screen).register((s,key)->{if(binding.matches(key))held[0]=false;});
            ScreenKeyboardEvents.allowKeyPress(screen).register((s,key)->{
                if(!binding.matches(key)||key.hasControlDown()||key.hasAltDown()||s.getFocused() instanceof EditBox
                    ||!ItemTips.onHypixel()||mc.player==null||!menu.getMenu().getCarried().isEmpty())return true;
                var slot=((HoveredSlotAccessor)menu).getReclaimedFlipHoveredSlot();
                if(slot==null||!slot.isActive()||!slot.hasItem())return true;
                if(held[0])return false;
                held[0]=true;
                long serial=++state.sequence;
                String id=uuid(slot.getItem());
                String name=mc.font.plainSubstrByWidth(slot.getItem().getHoverName().getString(),110);
                if(id.isEmpty()){
                    state.show(name,"No readable item UUID. Clipboard unchanged.");return false;
                }
                if(!key.hasShiftDown()){
                    mc.keyboardHandler.setClipboard(id);
                    state.show("UUID copied  /  "+name,"Only the item ID was copied.");return false;
                }
                int matches=0;
                for(var other:menu.getMenu().slots){
                    if(!other.isActive()||!other.hasItem()||
                        (other.container==slot.container&&other.getContainerSlot()==slot.getContainerSlot()))continue;
                    if(id.equals(uuid(other.getItem())))matches++;
                }
                String title=name+"  /  "+(matches==0?"No other slot matches":matches+" other slot(s) match");
                if(!core.externalHistory){
                    state.show(title,"Menu only. Online sales off in /rm privacy.");return false;
                }
                state.show(title,"Checking SkyCofl sales...");
                var connection=mc.getConnection();
                ItemHistory.check(id,result->mc.execute(()->{
                    if(serial==state.sequence && mc.getConnection()==connection && mc.gui.screen()==s && core.externalHistory)
                        state.show(title,result);
                }));
                return false;
            });
        });
    }
}
