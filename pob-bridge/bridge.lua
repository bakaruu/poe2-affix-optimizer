-- PoE2 Affix Optimizer: headless PathOfBuilding-PoE2 bridge.
--
-- Run from PathOfBuilding-PoE2's src/ directory with LuaJIT:
--   cd PathOfBuilding-PoE2/src
--   LUA_PATH="../runtime/lua/?.lua;../runtime/lua/?/init.lua;;" luajit /path/to/bridge.lua
--
-- Protocol: one JSON request per line on stdin, one JSON response per line on stdout.
-- Everything PoB itself prints goes to stderr, so stdout only carries responses.
--
--   {"id":1,"cmd":"ping"}
--   {"id":2,"cmd":"load","xml":"<PathOfBuilding2>...</PathOfBuilding2>"}
--   {"id":3,"cmd":"stats"}
--   {"id":4,"cmd":"evaluate","slot":"Ring 1","item":"Rarity: Rare\n...\nGold Ring\n+80 to maximum Life"}
--   {"id":5,"cmd":"skills"}
--   {"id":6,"cmd":"passives","maxDistance":5}
--   {"id":7,"cmd":"supports","group":10}
--   {"id":8,"cmd":"quit"}
--
-- The main skill is the build's mainSocketGroup: the Java side sets it in the XML before "load".
--
-- Responses: {"id":..,"ok":true,...} or {"id":..,"ok":false,"error":"..."}.

local stdout = io.stdout
io.output(io.stderr)
print = function(...)
	local parts = { }
	for i = 1, select("#", ...) do
		parts[i] = tostring((select(i, ...)))
	end
	io.stderr:write(table.concat(parts, "\t"), "\n")
end

dofile("HeadlessWrapper.lua")

local dkjson = require("dkjson")

-- Output keys copied into every stats answer. Missing keys are left out.
local STAT_KEYS = {
	-- offence
	"FullDPS", "FullDotDPS", "CombinedDPS", "TotalDPS", "TotalDotDPS", "AverageHit", "Speed", "CritChance", "CritMultiplier",
	"IgniteDPS", "IgniteChance", "BleedDPS", "PoisonDPS", "BurningGroundDPS", "WithIgniteDPS",
	-- utility: things that change how the build plays even when DPS does not move
	"CastRate", "HitSpeed", "Time", "AreaOfEffectRadiusMetres", "AreaOfEffectMod", "DurationMod", "ManaCost", "ManaPerSecondCost",
	"EffectiveMovementSpeedMod", "ProjectileSpeedMod", "ChainMax", "PierceCount", "ProjectileCount",
	"FreezeBuildupAvg", "HeavyStunBuildupAvg", "ShockChance", "ChillEffectMod", "LifeLeechRate", "ManaRegenRecovery", "LifeRegenRecovery",
	-- pools
	"Life", "LifeUnreserved", "EnergyShield", "Mana", "ManaUnreserved", "Spirit", "Ward",
	-- defences
	"Armour", "Evasion", "TotalEHP", "SecondMinimalMaximumHitTaken",
	"PhysicalMaximumHitTaken", "FireMaximumHitTaken", "ColdMaximumHitTaken", "LightningMaximumHitTaken", "ChaosMaximumHitTaken",
	"EffectiveBlockChance", "EffectiveSpellBlockChance", "BlockChance", "SpellBlockChance",
	-- resistances
	"FireResist", "ColdResist", "LightningResist", "ChaosResist",
	"FireResistTotal", "ColdResistTotal", "LightningResistTotal", "ChaosResistTotal",
	"FireResistOverCap", "ColdResistOverCap", "LightningResistOverCap", "ChaosResistOverCap",
	-- attributes and requirements
	"Str", "Dex", "Int", "ReqStr", "ReqDex", "ReqInt",
	-- misc
	"MovementSpeedMod",
}

-- dkjson writes an empty table as [], these must stay JSON objects
local function object(tbl)
	return setmetatable(tbl, { __jsontype = "object" })
end

local function collectStats(output)
	local stats = object({ })
	for _, key in ipairs(STAT_KEYS) do
		local value = output[key]
		if type(value) == "number" and value == value and value ~= math.huge and value ~= -math.huge then
			stats[key] = value
		end
	end
	-- PoB has no ...ResistMax output; the cap is the final value plus what is missing to reach it
	for _, elem in ipairs({ "Fire", "Cold", "Lightning", "Chaos" }) do
		local final, missing = output[elem .. "Resist"], output["Missing" .. elem .. "Resist"]
		if type(final) == "number" and type(missing) == "number" then
			stats[elem .. "ResistMax"] = final + missing
		end
	end
	-- One number to optimise for damage: Full DPS when the build marks skills for it, else the main skill.
	if (stats.FullDPS or 0) > 0 then
		stats.DPS = stats.FullDPS
	else
		stats.DPS = stats.CombinedDPS or stats.TotalDPS or 0
	end
	return stats
end

local function equippedItems()
	local items = object({ })
	for slotName, slot in pairs(build.itemsTab.slots) do
		local itemId = slot.selItemId
		if itemId and itemId ~= 0 and build.itemsTab.items[itemId] then
			items[slotName] = build.itemsTab.items[itemId].raw
		end
	end
	return items
end

local function mainSkillName()
	local env = build.calcsTab.mainEnv
	local skill = env and env.player and env.player.mainSkill
	if skill and skill.activeEffect and skill.activeEffect.grantedEffect then
		return skill.activeEffect.grantedEffect.name
	end
end

local calcFunc
local skillGroups, pointsInfo -- defined further down, used by load

local function buildInfo()
	return {
		className = build.spec and build.spec.curClassName,
		ascendancy = build.spec and build.spec.curAscendClassName,
		level = build.characterLevel,
		mainSkill = mainSkillName(),
	}
end

local handlers = { }

function handlers.ping()
	return { version = launch.versionNumber, loaded = calcFunc ~= nil }
end

function handlers.load(req)
	if type(req.xml) ~= "string" or req.xml == "" then
		error("load needs 'xml', the build XML (decode the PoB code first)")
	end
	loadBuildFromXML(req.xml, req.name or "bridge")
	if __mainObject__.promptMsg then
		local msg = __mainObject__.promptMsg
		__mainObject__.promptMsg = nil
		error("PoB could not load the build: " .. tostring(msg))
	end
	calcFunc = build.calcsTab:GetMiscCalculator()
	return { build = buildInfo(), stats = collectStats(build.calcsTab.mainOutput), items = equippedItems(),
		skills = skillGroups(), points = pointsInfo() }
end

function handlers.stats()
	if not calcFunc then error("no build loaded") end
	return { build = buildInfo(), stats = collectStats(build.calcsTab.mainOutput) }
end

function handlers.evaluate(req)
	if not calcFunc then error("no build loaded") end
	if type(req.slot) ~= "string" or not build.itemsTab.slots[req.slot] then
		error("unknown slot: " .. tostring(req.slot))
	end
	-- With repSlotName set and no repItem, PoB calculates the build with that slot empty.
	local override = { repSlotName = req.slot }
	if type(req.item) == "string" and req.item ~= "" then
		local item = new("Item"):Item(req.item)
		if not item.base then
			error("PoB could not parse the item (unknown base type?)")
		end
		override.repItem = item
	end
	local output = calcFunc(override, true)
	return { stats = collectStats(output) }
end

-- Skill groups, so the user can tell which one is the main skill.
function skillGroups()
	local groups = { }
	for index, group in ipairs(build.skillsTab.socketGroupList) do
		local gems = { }
		for _, gem in ipairs(group.gemList) do
			local effect = gem.gemData and gem.gemData.grantedEffect
			gems[#gems + 1] = object({
				name = gem.nameSpec,
				level = gem.level,
				quality = gem.quality,
				enabled = gem.enabled ~= false,
				support = effect and effect.support or false,
			})
		end
		local active = group.displaySkillList and group.displaySkillList[group.mainActiveSkill or 1]
		groups[#groups + 1] = object({
			index = index,
			label = group.label ~= "" and group.label or nil,
			slot = group.slot,
			enabled = group.enabled ~= false,
			main = index == build.mainSocketGroup,
			activeSkill = active and active.activeEffect and active.activeEffect.grantedEffect.name or nil,
			gems = gems,
		})
	end
	return groups
end

function handlers.skills()
	if not calcFunc then error("no build loaded") end
	return { mainSocketGroup = build.mainSocketGroup, groups = skillGroups() }
end

local function nodeInfo(node)
	return object({
		id = node.id,
		name = node.dn,
		type = node.type,
		stats = node.sd or { },
	})
end

function pointsInfo()
	local used = build.spec:CountAllocNodes()
	local extra = build.calcsTab.mainOutput and build.calcsTab.mainOutput.ExtraPoints or 0
	local quest = build.acts and build.maxActs and build.acts[build.maxActs] and build.acts[build.maxActs].questPoints or 0
	return { used = used, available = (build.characterLevel or 1) - 1 + quest + extra }
end

-- Passive tree what-ifs: every node within maxDistance points (with the nodes on its path), and every allocated
-- node that can be taken out alone (a leaf: nothing else depends on it). Calculated the same way as PoB's own
-- tree tooltips (calcFunc with addNodes / removeNodes).
function handlers.passives(req)
	if not calcFunc then error("no build loaded") end
	local maxDistance = tonumber(req.maxDistance) or 5
	local granted = build.calcsTab.mainEnv and build.calcsTab.mainEnv.grantedPassives or { }
	local base = calcFunc({ }, true)
	local add, remove = { }, { }
	for id, node in pairs(build.spec.nodes) do
		local usable = node.type ~= "ClassStart" and node.type ~= "AscendClassStart" and node.type ~= "Mastery"
			and not node.ascendancyName and not granted[id] and node.modKey ~= "" and node.sd and #node.sd > 0
		if usable and not node.alloc and node.path and node.pathDist and node.pathDist <= maxDistance
			-- far small nodes are only worth it as part of the path to something bigger, which is measured too
			and (node.pathDist == 1 or node.type == "Notable" or node.type == "Keystone" or node.type == "Socket") then
			local pathNodes, pathNames = { }, { }
			for _, pathNode in ipairs(node.path) do
				pathNodes[pathNode] = true
				if pathNode ~= node then
					pathNames[#pathNames + 1] = nodeInfo(pathNode)
				end
			end
			local info = nodeInfo(node)
			info.distance = node.pathDist
			info.path = pathNames
			info.result = collectStats(calcFunc({ addNodes = pathNodes }, true))
			add[#add + 1] = info
		elseif usable and node.alloc and node.depends and #node.depends == 1 then
			local info = nodeInfo(node)
			info.result = collectStats(calcFunc({ removeNodes = { [node] = true } }, true))
			remove[#remove + 1] = info
		end
	end
	return { base = collectStats(base), add = add, remove = remove, points = pointsInfo() }
end

local function findGroup(index)
	local group = build.skillsTab.socketGroupList[index or build.mainSocketGroup]
	if not group then error("no skill group " .. tostring(index)) end
	return group
end

-- Calculates with gemList[i] replaced by gemData (or disabled when gemData is nil), then puts it back.
local function withGem(gemInstance, gemData)
	local saved = { gemData = gemInstance.gemData, level = gemInstance.level, enabled = gemInstance.enabled,
		displayEffect = gemInstance.displayEffect, skillId = gemInstance.skillId, gemId = gemInstance.gemId,
		nameSpec = gemInstance.nameSpec }
	if gemData then
		gemInstance.gemData = gemData
		gemInstance.skillId = gemData.grantedEffectId
		gemInstance.gemId = gemData.id
		gemInstance.nameSpec = gemData.name
		gemInstance.level = build.skillsTab:ProcessGemLevel(gemData)
		gemInstance.displayEffect = nil
	else
		gemInstance.enabled = false
	end
	local ok, output = pcall(calcFunc, nil, true)
	for k, v in pairs(saved) do gemInstance[k] = v end
	if not ok then error(output, 0) end
	return output
end

-- Support gem what-ifs for one skill group (the main one by default): what each current support is worth
-- (the group without it) and every compatible support in its place.
function handlers.supports(req)
	if not calcFunc then error("no build loaded") end
	local group = findGroup(tonumber(req.group))
	local activeSkills = group.displaySkillList or { }
	if not activeSkills[1] then error("that skill group has no active skill") end
	local inUse = { }
	for _, g in ipairs(build.skillsTab.socketGroupList) do
		for _, gem in ipairs(g.gemList) do
			if gem.gemData then inUse[gem.gemData.id] = (inUse[gem.gemData.id] or 0) + 1 end
		end
	end
	local candidates = { }
	for gemId, gemData in pairs(build.data.gems) do
		local effect = gemData.grantedEffect
		if effect.support and not effect.legacy and not effect.fromItem and not inUse[gemId] then
			for _, activeSkill in ipairs(activeSkills) do
				if calcLib.canGrantedEffectSupportActiveSkill(effect, activeSkill) then
					candidates[#candidates + 1] = gemData
					break
				end
			end
		end
	end
	table.sort(candidates, function(a, b) return a.name < b.name end)
	local base = calcFunc({ }, true)
	local current = { }
	for index, gem in ipairs(group.gemList) do
		local effect = gem.gemData and gem.gemData.grantedEffect
		if effect and effect.support and gem.enabled ~= false then
			local swaps = { }
			for _, gemData in ipairs(candidates) do
				swaps[#swaps + 1] = object({ name = gemData.name, lineage = gemData.grantedEffect.isLineage or false,
					result = collectStats(withGem(gem, gemData)) })
			end
			current[#current + 1] = object({
				index = index,
				name = gem.nameSpec,
				without = collectStats(withGem(gem, nil)),
				swaps = swaps,
			})
		end
	end
	return { base = collectStats(base), group = tonumber(req.group) or build.mainSocketGroup,
		activeSkill = activeSkills[1].activeEffect.grantedEffect.name, supports = current, candidates = #candidates }
end

local function respond(tbl)
	stdout:write(dkjson.encode(tbl), "\n")
	stdout:flush()
end

respond({ id = 0, ok = true, ready = true, version = launch.versionNumber })

for line in io.stdin:lines() do
	if line:match("%S") then
		local req, _, decodeErr = dkjson.decode(line)
		if type(req) ~= "table" then
			respond({ ok = false, error = "bad json: " .. tostring(decodeErr) })
		elseif req.cmd == "quit" then
			respond({ id = req.id, ok = true })
			break
		else
			local handler = handlers[req.cmd]
			if not handler then
				respond({ id = req.id, ok = false, error = "unknown cmd: " .. tostring(req.cmd) })
			else
				local ok, result = xpcall(handler, debug.traceback, req)
				if ok then
					result.id = req.id
					result.ok = true
					respond(result)
				else
					respond({ id = req.id, ok = false, error = tostring(result) })
				end
			end
		end
	end
end
