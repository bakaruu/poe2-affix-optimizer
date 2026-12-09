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
--   {"id":5,"cmd":"quit"}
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
	return { build = buildInfo(), stats = collectStats(build.calcsTab.mainOutput), items = equippedItems() }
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
