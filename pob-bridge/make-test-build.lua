-- Makes the sample build used by the tests (src/test/resources/builds/sorceress-flameblast-level60.xml):
-- a level 60 Sorceress with ~42 passives taken towards the closest fire/spell/energy shield notables, Flameblast
-- with three supports (main skill) and Fireball with one. No gear, so resistances are at their penalty.
--
--   cd .pob/PathOfBuilding-PoE2/src
--   LUA_PATH="../runtime/lua/?.lua;../runtime/lua/?/init.lua;;" LUA_CPATH="../../lib/?.so;;" \
--     ../../bin/luajit ../../../pob-bridge/make-test-build.lua > ../../../src/test/resources/builds/sorceress-flameblast-level60.xml
io.output(io.stderr)
print = function(...) local t = { } for i = 1, select("#", ...) do t[i] = tostring((select(i, ...))) end io.stderr:write(table.concat(t, "\t"), "\n") end
dofile("HeadlessWrapper.lua")
newBuild()
local spec = build.spec
local classId
for id, cls in pairs(spec.tree.classes) do if cls.name == "Sorceress" then classId = id end end
spec:SelectClass(classId)
build.characterLevel = 60
build.characterLevelAutoMode = false
local function points() local n=0 for id,node in pairs(spec.allocNodes) do if node.type~="ClassStart" and not node.ascendancyName then n=n+1 end end return n end
-- greedily allocate the closest notables that mention fire/spell/energy shield
for i = 1, 40 do
  local best, bestDist
  for id, node in pairs(spec.nodes) do
    if not node.alloc and node.path and node.type == "Notable" and not node.ascendancyName then
      local text = table.concat(node.sd or {}, " ")
      if text:find("Fire") or text:find("Spell") or text:find("Energy Shield") or text:find("Ignite") then
        if not bestDist or node.pathDist < bestDist then best, bestDist = node, node.pathDist end
      end
    end
  end
  if not best or points() + bestDist > 45 then break end
  spec:AllocNode(best)
end
io.stderr:write("allocated ", points(), "\n")
build.skillsTab:PasteSocketGroup("Label: Main\nFlameblast 20/0  1\nControlled Destruction 1/0  1\nFire Penetration I 1/0  1\nMagnified Area I 1/0  1\n")
build.skillsTab:PasteSocketGroup("Label: Second\nFireball 15/0  1\nRapid Casting I 1/0  1\n")
build.mainSocketGroup = 1
runCallback("OnFrame")
build.buildFlag = true
runCallback("OnFrame")
io.stdout:write(build:SaveDB("gen"))
