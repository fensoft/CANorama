param([string]$DbcPath=(Join-Path $PSScriptRoot '../build/c4-preset-audit/B5_LS.CONF.dbc'),[switch]$Check)
$ErrorActionPreference='Stop'
$expected='8373def19c1855eb7d0b5f1c49a6d06083f41c60ce832508232c34b196e0d1cf'
if((Get-FileHash -LiteralPath $DbcPath -Algorithm SHA256).Hash.ToLowerInvariant() -ne $expected){throw 'Use the audited B5/c4 LS.CONF DBC from the bundled PSA-RE revision.'}
$definitions=@{};$message=0
foreach($line in [IO.File]::ReadAllLines([IO.Path]::GetFullPath($DbcPath))){
 $frame=[regex]::Match($line,'^BO_ (\d+) ');if($frame.Success){$message=[long]$frame.Groups[1].Value}
 $signal=[regex]::Match($line,'^ SG_ (\w+).*?\[([^|]+)\|([^\]]+)\] "([^"]*)"')
 if($signal.Success){$definitions["${message}:$($signal.Groups[1].Value)"]=@{name=$signal.Groups[1].Value;min=[double]::Parse($signal.Groups[2].Value,[Globalization.CultureInfo]::InvariantCulture);max=[double]::Parse($signal.Groups[3].Value,[Globalization.CultureInfo]::InvariantCulture);unit=$signal.Groups[4].Value}}
}
function Signal($Key,[double]$Factor=1,[double]$Offset=0,$Guard=''){
 if(!$definitions.ContainsKey($Key)){throw "Missing audited signal: $Key"};if($Guard -and !$definitions.ContainsKey($Guard)){throw "Missing validity signal: $Guard"}
 $definition=$definitions[$Key]
 $boundMax=$definition.max;if($Key -eq '246:MAIN_STATUS'){$boundMax=2}
 return [ordered]@{key='dbc';dbc=$expected;bus='Confort';signal=$Key;label=$definition.name;factor=$Factor;offset=$Offset;min=$definition.min;max=$boundMax;bounded=$true;guardSignal=$Guard;guardValue=0}
}
function Widget($Id,$Type,$Title,$Key,$Unit,[int]$X,[int]$Y,[int]$W,[int]$H,$Renderer='digital',[double]$Min=0,[double]$Max=100,$Guard=''){
 $source=if($Key -and $Key.Contains(':')){Signal $Key 1 0 $Guard}else{[ordered]@{key=$Key}}
 $precision=if($Unit -in @('L/100 km','V')){1}else{0}
 return [ordered]@{id=$Id;type=$Type;title=$Title;unit=$Unit;source=$source;x=$X;y=$Y;w=$W;h=$H;renderer=$Renderer;min=$Min;max=$Max;decimals=$precision;color=0;enabled=$true;threshold=0;onText='Actif';offText='Inactif';trigger='always';position='top_right';seconds=3;size=100;inputs=[ordered]@{}}
}
function CommonOverlays($Prefix){
 $radar=Widget "$Prefix-overlay-radar" 'radar' 'Radar de recul' '246:REVERSE_STATUS' '' 0 0 3 3 'radar' 0 1
 $radar.trigger='reverse';$radar.inputs['reverse']=Signal '246:REVERSE_STATUS';$radar.inputs['parkingVisible']=Signal '225:AAS_DISPLAY_REQUEST'
 $sensors=@{frontLeft='FRONT_LEFT_STATUS';frontCenter='FRONT_MIDDLE_STATUS';frontRight='FRONT_RIGHT_STATUS';rearLeft='REAR_LEFT_STATUS';rearCenter='REAR_MIDDLE_STATUS';rearRight='REAR_RIGHT_STATUS'}
 foreach($sensor in $sensors.Keys){$radar.inputs[$sensor]=Signal "225:$($sensors[$sensor])" -1 7}
 $volume=Widget "$Prefix-overlay-volume" 'volume' 'Volume' '421:VOLUME' '%' 0 0 3 1 'bar' 0 100;$volume.source=Signal '421:VOLUME' (100.0/30);$volume.trigger='change';$volume.position='top_center'
 $brightness=Widget "$Prefix-overlay-brightness" 'brightness' 'Luminosité' '54:BRIGHTNESS' '%' 0 0 3 1 'bar' 0 100;$brightness.source=Signal '54:BRIGHTNESS' (100.0/15);$brightness.trigger='change';$brightness.position='bottom_center'
 return @($radar,$volume,$brightness)
}
function Footer($Prefix){return @(
 (Widget "$Prefix-contact" 'ignition' 'Contact' '246:MAIN_STATUS' '' 4 4 1 1 'led' 0 1),
 (Widget "$Prefix-reverse" 'reverse' 'Marche arrière' '246:REVERSE_STATUS' '' 5 4 1 1 'led' 0 1),
 (Widget "$Prefix-link" 'connection' 'Liaison CAN' 'esp' '' 6 4 2 1 'connection' 0 1)
)}
$profiles=[ordered]@{}
$profiles['c4-i-conduite']=@(
 (Widget 'drive-speed' 'speed' 'Vitesse' '182:SPEED' 'km/h' 0 0 3 3 'dial' 0 240),
 (Widget 'drive-rpm' 'rpm' 'Régime moteur' '182:RPM' 'tr/min' 3 0 3 3 'dial' 0 8000),
 (Widget 'drive-temp' 'temp' 'Temp. moteur' '246:COOLANT_TEMPERATURE' '°C' 6 0 2 2 'arc' -40 130),
 (Widget 'drive-tank' 'bar' 'Réservoir' '353:FILTERED_FUEL_LEVEL' '%' 6 2 2 1 'bar' 0 100),
 (Widget 'drive-fuel' 'fuel' 'Conso. instantanée' '545:TRIP_INSTANT_FUEL_CONSUMPTION' 'L/100 km' 0 3 2 1 'digital' 0 30 '545:CHECK_CONSUMPTION'),
 (Widget 'drive-average' 'averageFuel' 'Moyenne trajet 1' '673:MEAN_CONSUMPTION' 'L/100 km' 2 3 2 1 'digital' 0 30),
 (Widget 'drive-outside' 'digital' 'Temp. extérieure' '246:EXTERNAL_FILTERED_TEMPERATURE' '°C' 4 3 2 1 'digital' -40 85),
 (Widget 'drive-oil' 'digital' 'Temp. huile' '353:ENGINE_OIL_TEMPERATURE' '°C' 6 3 2 1 'digital' -40 150),
 (Widget 'drive-clock' 'clock' 'Horloge' '' '' 0 4 2 1 'clock' 0 1),
 (Widget 'drive-voltage' 'digital' 'Alim. calculateur frein' '230:BATTERY_VOLTAGE_UC_BRAKE' 'V' 2 4 2 1 'digital' 7 18.5)
) + (Footer 'drive')
$profiles['c4-i-economie']=@(
 (Widget 'eco-fuel' 'fuel' 'Conso. instantanée' '545:TRIP_INSTANT_FUEL_CONSUMPTION' 'L/100 km' 0 0 4 3 'history' 0 30 '545:CHECK_CONSUMPTION'),
 (Widget 'eco-speed' 'speed' 'Vitesse' '182:SPEED' 'km/h' 4 0 2 2 'digital' 0 240),
 (Widget 'eco-tank' 'bar' 'Réservoir' '353:FILTERED_FUEL_LEVEL' '%' 6 0 2 2 'arc' 0 100),
 (Widget 'eco-range' 'digital' 'Autonomie' '545:AUTONOMY' 'km' 4 2 2 1 'digital' 0 2000 '545:CHECK_AUTONOMY'),
 (Widget 'eco-average1' 'averageFuel' 'Moyenne trajet 1' '673:MEAN_CONSUMPTION' 'L/100 km' 6 2 2 1 'digital' 0 30),
 (Widget 'eco-average2' 'digital' 'Moyenne trajet 2' '609:MEAN_CONSUMPTION' 'L/100 km' 0 3 2 1 'digital' 0 30),
 (Widget 'eco-outside' 'digital' 'Temp. extérieure' '246:EXTERNAL_FILTERED_TEMPERATURE' '°C' 2 3 2 1 'digital' -40 85),
 (Widget 'eco-coolant' 'temp' 'Temp. moteur' '246:COOLANT_TEMPERATURE' '°C' 4 3 2 1 'digital' -40 130),
 (Widget 'eco-oil' 'digital' 'Temp. huile' '353:ENGINE_OIL_TEMPERATURE' '°C' 6 3 2 1 'digital' -40 150),
 (Widget 'eco-speedmean' 'digital' 'Vitesse moyenne trajet 1' '673:MEAN_SPEED' 'km/h' 0 4 2 1 'digital' 0 250),
 (Widget 'eco-clock' 'clock' 'Horloge' '' '' 2 4 2 1 'clock' 0 1)
) + (Footer 'eco')
$profiles['c4-i-diagnostic']=@(
 (Widget 'diag-temp' 'temp' 'Temp. moteur' '246:COOLANT_TEMPERATURE' '°C' 0 0 4 2 'history' -40 130),
 (Widget 'diag-oil' 'history' 'Temp. huile' '353:ENGINE_OIL_TEMPERATURE' '°C' 4 0 4 2 'history' -40 150),
 (Widget 'diag-rpm' 'rpm' 'Régime moteur' '182:RPM' 'tr/min' 0 2 2 2 'dial' 0 8000),
 (Widget 'diag-voltage' 'digital' 'Alim. calculateur frein' '230:BATTERY_VOLTAGE_UC_BRAKE' 'V' 2 2 2 2 'digital' 7 18.5),
 (Widget 'diag-speed' 'speed' 'Vitesse' '182:SPEED' 'km/h' 4 2 2 2 'digital' 0 240),
 (Widget 'diag-tank' 'bar' 'Réservoir' '353:FILTERED_FUEL_LEVEL' '%' 6 2 2 1 'bar' 0 100),
 (Widget 'diag-outside' 'digital' 'Temp. extérieure' '246:EXTERNAL_FILTERED_TEMPERATURE' '°C' 6 3 2 1 'digital' -40 85),
 (Widget 'diag-mil' 'fault' 'Voyant EOBD / MIL' '360:EOBD_FAULT' '' 0 4 1 1 'led' 0 1),
 (Widget 'diag-ecm' 'led' 'Défaut calculateur moteur' '360:ENGINE_FAULT' '' 1 4 1 1 'led' 0 1),
 (Widget 'diag-oilpressure' 'led' 'Alerte pression huile' '360:OIL_PRESSURE_ALERT' '' 2 4 1 1 'led' 0 1),
 (Widget 'diag-coolant' 'led' 'Alerte refroidissement' '360:COOLANT_TEMPERATURE_ALERT' '' 3 4 1 1 'led' 0 1)
) + (Footer 'diag')
$radar=(CommonOverlays 'comfort')[0];$radar.id='comfort-radar';$radar.x=0;$radar.y=0;$radar.w=4;$radar.h=4
$volume=Widget 'comfort-volume' 'volume' 'Volume' '421:VOLUME' '%' 4 2 4 1 'bar' 0 100;$volume.source=Signal '421:VOLUME' (100.0/30)
$brightness=Widget 'comfort-brightness' 'brightness' 'Luminosité' '54:BRIGHTNESS' '%' 4 3 4 1 'bar' 0 100;$brightness.source=Signal '54:BRIGHTNESS' (100.0/15)
$profiles['c4-i-confort']=@(
 $radar,
 (Widget 'comfort-outside' 'digital' 'Temp. extérieure' '246:EXTERNAL_FILTERED_TEMPERATURE' '°C' 4 0 2 2 'digital' -40 85),
 (Widget 'comfort-cabin' 'digital' 'Temp. habitacle mesurée' '400:CABIN_AIR_TEMPERATURE' '°C' 6 0 2 2 'digital' -40 80),
 $volume,$brightness,
 (Widget 'comfort-clock' 'clock' 'Horloge' '' '' 0 4 2 1 'clock' 0 1),
 (Widget 'comfort-tank' 'bar' 'Réservoir' '353:FILTERED_FUEL_LEVEL' '%' 2 4 2 1 'bar' 0 100)
) + (Footer 'comfort')
$names=@('C4 I · Conduite','C4 I · Économie','C4 I · Diagnostic','C4 I · Confort et stationnement');$index=0
$destination=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../assets/dashboard-presets'));[IO.Directory]::CreateDirectory($destination) | Out-Null
foreach($entry in $profiles.GetEnumerator()){
 $overlays=@(CommonOverlays $entry.Key)
 if($entry.Key -eq 'c4-i-diagnostic'){$alert=Widget 'diag-overlay-temp' 'alarm' 'Température moteur élevée' '246:COOLANT_TEMPERATURE' '°C' 0 0 3 1 'condition' -40 150;$alert.threshold=105;$alert.trigger='above';$alert.onText='TEMPÉRATURE MOTEUR ÉLEVÉE';$alert.position='center';$alert.color=-346766;$overlays+=@($alert)}
 $document=[ordered]@{format='CANorama.dashboard';version=1;columns=8;rows=5;name=$names[$index];description='Citroën C4 I / B5-c4 (2004–2011), bus Confort. Signaux PSA-RE décodés, valeurs hors plage masquées. Conso instantanée et autonomie respectent leurs indicateurs de validité. Radar en barres de proximité inversées ; pas de distance en cm. Volume en affichage uniquement ; luminosité avec autorisation Android. Température habitacle mesurée, pas une fausse consigne de climatisation.';vehicle=[ordered]@{car='B5';version='c4';bus='LS.CONF';revision='67f7581e7622410efdbb29c7eda3b86982b9b450'};dbc=[ordered]@{sha256=$expected;label='Citroën C4 I · B5/c4 · AEE2004.full'};widgets=@($entry.Value);overlays=$overlays;overlayPositions=[ordered]@{}}
 $text=($document | ConvertTo-Json -Depth 20)+"`n";$path=Join-Path $destination ($entry.Key+'.json')
 if($Check){if(![IO.File]::Exists($path) -or [IO.File]::ReadAllText($path).Replace("`r`n","`n") -cne $text.Replace("`r`n","`n")){throw "Preset not reproducible: $path"}}else{[IO.File]::WriteAllText($path,$text,(New-Object Text.UTF8Encoding($false)))}
 Write-Output "$($entry.Key): $($entry.Value.Count) widgets, $($overlays.Count) overlays, verified C4 I signal keys";$index++
}
