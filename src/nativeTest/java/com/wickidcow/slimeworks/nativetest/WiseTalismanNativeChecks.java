package com.wickidcow.slimeworks.nativetest;

import com.wickidcow.slimeworks.WiseTalismanExperience;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerExpChangeEvent;

import java.lang.reflect.Proxy;
import java.util.EnumSet;
import java.util.UUID;
import java.util.logging.Logger;

/** Actual Paper event objects; synthetic player/orb getters, not live pickup. */
final class WiseTalismanNativeChecks {
    private WiseTalismanNativeChecks() {}

    static void run(World world, Logger logger) {
        var f=new Fixture(world);
        int boosted=0;
        for(int roll=0;roll<100;roll++) {
            var e=f.event(7);
            var plan=WiseTalismanExperience.plan(e);
            check(plan!=null,"Eligible source refused");
            boolean success=WiseTalismanExperience.apply(plan,roll);
            if(success) boosted++;
            check(e.getAmount()==(roll<20?14:7),"Wrong XP proposal");
            check(!WiseTalismanExperience.apply(plan,0),"Same plan retried");
            check(e.getAmount()==(roll<20?14:7),"Retry changed XP proposal");
        }
        check(boosted==20,"Expected exactly 20/100 successes");
        var allowed=EnumSet.of(ExperienceOrb.SpawnReason.BLOCK_BREAK,ExperienceOrb.SpawnReason.ENTITY_DEATH,
                ExperienceOrb.SpawnReason.BREED,ExperienceOrb.SpawnReason.FISHING,
                ExperienceOrb.SpawnReason.FURNACE,ExperienceOrb.SpawnReason.VILLAGER_TRADE);
        for(var reason:ExperienceOrb.SpawnReason.values()) {
            f.reason=reason;
            var e=f.event(7);
            check((WiseTalismanExperience.plan(e)!=null)==allowed.contains(reason),"Wrong provenance policy: "+reason);
            check(e.getAmount()==7,"Planning modified event");
        }
        f.reason=ExperienceOrb.SpawnReason.BLOCK_BREAK;
        for(int n:new int[]{Integer.MIN_VALUE,-1,0,1025,Integer.MAX_VALUE})
            check(WiseTalismanExperience.plan(f.event(n))==null,"Invalid amount admitted: "+n);
        check(WiseTalismanExperience.plan(new PlayerExpChangeEvent(f.player,null,7))==null,"Source-less XP admitted");
        f.balance=Integer.MAX_VALUE-13;
        check(WiseTalismanExperience.plan(f.event(7))==null,"Overflowing balance admitted");
        f.balance=Integer.MAX_VALUE-14;
        var edge=f.event(7);
        check(WiseTalismanExperience.apply(WiseTalismanExperience.plan(edge),19) && edge.getAmount()==14,
                "Valid integer boundary refused");
        f.balance=100;
        f.orbAmount=6;
        check(WiseTalismanExperience.plan(f.event(7))==null,"Event exceeds source amount");
        f.orbAmount=7;
        for(int count:new int[]{0,2,64}) {
            f.orbCount=count;
            check(WiseTalismanExperience.plan(f.event(7))==null,"Merged or invalid orb admitted");
        }
        f.orbCount=1;
        f.trigger=null;
        check(WiseTalismanExperience.plan(f.event(7))==null,"Unattributed orb admitted");
        f.trigger=UUID.randomUUID();
        check(WiseTalismanExperience.plan(f.event(7))==null,"Foreign trigger admitted");
        f.trigger=f.id;
        f.valid=false;
        check(WiseTalismanExperience.plan(f.event(7))==null,"Invalid orb admitted");
        f.valid=true;
        f.sameWorld=false;
        check(WiseTalismanExperience.plan(f.event(7))==null,"Foreign world admitted");
        f.sameWorld=true;
        f.online=false;
        check(WiseTalismanExperience.plan(f.event(7))==null,"Offline player admitted");
        f.online=true; f.dead=true;
        check(WiseTalismanExperience.plan(f.event(7))==null,"Dead player admitted");
        f.dead=false;
        for(var mode:new GameMode[]{GameMode.CREATIVE,GameMode.SPECTATOR}) {
            f.mode=mode;
            check(WiseTalismanExperience.plan(f.event(7))==null,"Ineligible mode admitted");
        }
        f.mode=GameMode.ADVENTURE;
        for(int roll:new int[]{-1,20,100,Integer.MAX_VALUE}) {
            var e=f.event(7);
            var plan=WiseTalismanExperience.plan(e);
            check(plan!=null && !WiseTalismanExperience.apply(plan,roll) &&
                    !WiseTalismanExperience.apply(plan,0) && e.getAmount()==7,"Invalid/missed roll retried");
        }
        var stale=f.event(7);
        var old=WiseTalismanExperience.plan(stale);
        stale.setAmount(6);
        check(!WiseTalismanExperience.apply(old,0) && stale.getAmount()==6,"Stale amount overwritten");
        stale=f.event(7); old=WiseTalismanExperience.plan(stale);
        f.reason=ExperienceOrb.SpawnReason.CUSTOM;
        check(!WiseTalismanExperience.apply(old,0) && stale.getAmount()==7,"Changed provenance admitted");
        f.reason=ExperienceOrb.SpawnReason.BLOCK_BREAK;
        stale=f.event(7); old=WiseTalismanExperience.plan(stale);
        f.balance++;
        check(!WiseTalismanExperience.apply(old,0) && stale.getAmount()==7,"Changed XP balance overwritten");
        stale=f.event(7); old=WiseTalismanExperience.plan(stale);
        f.trigger=null;
        check(!WiseTalismanExperience.apply(old,0) && stale.getAmount()==7,"Changed attribution admitted");
        f.trigger=f.id;
        stale=f.event(7); old=WiseTalismanExperience.plan(stale);
        f.orbAmount=8;
        check(!WiseTalismanExperience.isCurrent(old) && !WiseTalismanExperience.apply(old,0) &&
                stale.getAmount()==7,"Changed orb value admitted");
        f.orbAmount=7;
        stale=f.event(7); old=WiseTalismanExperience.plan(stale);
        f.orbCount=2;
        check(!WiseTalismanExperience.apply(old,0) && stale.getAmount()==7,"Merged orb during admission accepted");
        f.orbCount=1;
        var recovered=f.event(7);
        check(WiseTalismanExperience.apply(WiseTalismanExperience.plan(recovered),0) &&
                recovered.getAmount()==14 && f.balance==101 && f.orbAmount==7,"Recovery or external state conservation failed");
        logger.info("SLIMEWORKS_NATIVE_WISE_PREFLIGHT_PASS (20/100 proposals, source restrictions, overflow, stale plans and one-shot conservation)");
    }

    private static final class Fixture {
        final UUID id=UUID.randomUUID();
        UUID trigger=id;
        ExperienceOrb.SpawnReason reason=ExperienceOrb.SpawnReason.BLOCK_BREAK;
        int balance=100,orbAmount=7,orbCount=1;
        boolean online=true,dead,valid=true,sameWorld=true;
        GameMode mode=GameMode.SURVIVAL;
        final Player player;
        final ExperienceOrb orb;
        Fixture(World world) {
            player=(Player)Proxy.newProxyInstance(Player.class.getClassLoader(),new Class<?>[]{Player.class},
                    (self,method,args)->switch(method.getName()) {
                        case "isOnline" -> online;
                        case "isDead" -> dead;
                        case "getGameMode" -> mode;
                        case "getWorld" -> world;
                        case "getUniqueId" -> id;
                        case "calculateTotalExperiencePoints" -> balance;
                        default -> throw new AssertionError("Unexpected player access: "+method.getName());
                    });
            orb=(ExperienceOrb)Proxy.newProxyInstance(ExperienceOrb.class.getClassLoader(),new Class<?>[]{ExperienceOrb.class},
                    (self,method,args)->switch(method.getName()) {
                        case "getWorld" -> sameWorld?world:null;
                        case "isValid" -> valid;
                        case "getSpawnReason" -> reason;
                        case "getTriggerEntityId" -> trigger;
                        case "getExperience" -> orbAmount;
                        case "getCount" -> orbCount;
                        default -> throw new AssertionError("Unexpected orb access: "+method.getName());
                    });
        }
        PlayerExpChangeEvent event(int amount) {return new PlayerExpChangeEvent(player,orb,amount);}
    }

    private static void check(boolean ok,String message) {if(!ok) throw new AssertionError(message);}
}
