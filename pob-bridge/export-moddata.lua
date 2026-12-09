-- Exports the affix pool of one item class from PathOfBuilding-PoE2's Data/ModItem.lua to the
-- optimizer's mod data JSON (src/main/resources/moddata/<class>.json).
--
-- Run from PathOfBuilding-PoE2's src/ directory:
--   LUA_PATH="../runtime/lua/?.lua;;" luajit /path/to/export-moddata.lua ring Ring "Ring 1,Ring 2" > ring.json
--
-- Arguments: weight key (as in ModItem.lua), PoB base type, comma-separated PoB slot names.
-- Each mod is written at its best roll (the top of each "(min-max)" range).

local dkjson = require("dkjson")

local weightKey, baseType, slotList = arg[1], arg[2], arg[3]
if not (weightKey and baseType and slotList) then
	io.stderr:write("usage: export-moddata.lua <weightKey> <baseType> <slots>\n")
	os.exit(1)
end

local mods = dofile("Data/ModItem.lua")

local function bestRoll(line)
	-- "(5-8)" -> "8", "(-10--5)" -> "-5", "(1.5-2)" -> "2"
	return (line:gsub("%((%-?[%d%.]+)%-(%-?[%d%.]+)%)", function(_, max) return max end))
end

local function canRoll(mod)
	for i, key in ipairs(mod.weightKey or { }) do
		if key == weightKey then
			return (mod.weightVal[i] or 0) > 0
		end
	end
	return false
end

-- Collect the mods that can roll, grouped by mod group.
local byGroup = { }
for id, mod in pairs(mods) do
	if (mod.type == "Prefix" or mod.type == "Suffix") and canRoll(mod) then
		byGroup[mod.group] = byGroup[mod.group] or { }
		table.insert(byGroup[mod.group], { id = id, mod = mod })
	end
end

local affixes = { }
local groups = { }
for group in pairs(byGroup) do table.insert(groups, group) end
table.sort(groups)
for _, group in ipairs(groups) do
	local entries = byGroup[group]
	-- tier 1 = highest required level
	table.sort(entries, function(a, b)
		if a.mod.level ~= b.mod.level then return a.mod.level > b.mod.level end
		return a.id < b.id
	end)
	for tier, entry in ipairs(entries) do
		local lines = { }
		for _, line in ipairs(entry.mod) do
			table.insert(lines, bestRoll(line))
		end
		table.insert(affixes, {
			id = entry.id,
			group = group,
			type = entry.mod.type:upper(),
			tier = tier,
			minLevel = entry.mod.level,
			lines = lines,
			tags = entry.mod.modTags or { },
		})
	end
end

-- Base types of this class that can be bought or dropped normally
local bases = { }
local baseFile = loadfile("Data/Bases/" .. weightKey .. ".lua")
if baseFile then
	local itemBases = { }
	baseFile()(itemBases)
	local seen = { }
	for _, base in pairs(itemBases) do
		if base.type == baseType and not (base.tags and base.tags.not_for_sale) and not seen[base.name] then
			seen[base.name] = true
			table.insert(bases, base.name)
		end
	end
	table.sort(bases)
end

local slots = { }
for slot in slotList:gmatch("[^,]+") do table.insert(slots, slot) end

local versionFile = io.open("../manifest.xml")
local pobVersion = versionFile and versionFile:read("*a"):match('<Version number="([^"]+)"') or "unknown"
if versionFile then versionFile:close() end

io.write(dkjson.encode({
	itemClass = baseType,
	slots = slots,
	bases = bases,
	gameVersion = "PathOfBuilding-PoE2 " .. pobVersion,
	source = "PathOfBuilding-PoE2 src/Data/ModItem.lua, weight key '" .. weightKey .. "', best roll of each tier",
	affixes = affixes,
}, { indent = true, keyorder = { "itemClass", "slots", "bases", "gameVersion", "source", "affixes", "id", "group", "type", "tier", "minLevel", "lines", "tags" } }))
io.write("\n")
