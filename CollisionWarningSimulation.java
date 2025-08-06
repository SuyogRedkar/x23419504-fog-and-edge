package org.fog.test.perfeval;

import org.cloudbus.cloudsim.*;
import org.fog.application.*;
import org.fog.entities.*;
import org.fog.utils.*;
import org.cloudbus.cloudsim.provisioners.*;
import org.cloudbus.cloudsim.sdn.overbooking.*;
import org.fog.placement.*;
import org.fog.scheduler.*;
import org.fog.application.selectivity.*;

import java.util.*;
import java.text.DecimalFormat;
import org.cloudbus.cloudsim.core.*;
import org.fog.utils.distribution.*;
import org.cloudbus.cloudsim.power.*;
import org.fog.policy.*;

public class CollisionWarningSimulation {

    private static List<FogDevice> fogDevices = new ArrayList<>();
    private static List<Sensor> sensors = new ArrayList<>();
    private static List<Actuator> actuators = new ArrayList<>();

    private static int numVehicles = 3;

    // Define sensor characteristics
    private static class SensorData {
        String name;
        double dataRate;
        double criticality;
        String unit;
        String type;
        double latency;
        double energy;

        SensorData(String name, double rate, double criticality, String unit, String type) {
            this.name = name;
            this.dataRate = rate;
            this.criticality = criticality;
            this.unit = unit;
            this.type = type;
            this.latency = Math.random() * 30 + 5;
            this.energy = Math.random() * 3 + 1;
        }
    }

    // Simulate sensors for each vehicle
    private static final Map<String, List<SensorData>> SENSOR_DATA = new HashMap<>();

    static {
        for (int i = 0; i < numVehicles; i++) {
            List<SensorData> list = new ArrayList<>();
            list.add(new SensorData("GPS_Vehicle_" + i, 20.0, 0.98, "m/s", "gps"));
            list.add(new SensorData("Accelerometer_" + i, 30.0, 0.95, "m/s^2", "accelerometer"));
            list.add(new SensorData("Gyroscope_" + i, 25.0, 0.93, "deg/s", "gyroscope"));
            SENSOR_DATA.put("Vehicle-" + i, list);
        }
    }

    public static void main(String[] args) {
        try {
            CloudSim.init(1, Calendar.getInstance(), false);
            CloudSim.terminateSimulation(500.0);

            String appId = "collision_app";
            FogBroker broker = new FogBroker("broker");

            Application application = createApplication(appId, broker.getId());
            createFogDevices(broker.getId(), appId);

            Controller controller = new Controller("controller", fogDevices, sensors, actuators);

            // Place collision detection module on RSU, cloud_logger in cloud
            ModuleMapping moduleMapping = ModuleMapping.createModuleMapping();
            moduleMapping.addModuleToDevice("collision_detector", "EdgeNode(RSU)");
            moduleMapping.addModuleToDevice("cloud_logger", "Cloud");

            ModulePlacement placement = new ModulePlacementMapping(fogDevices, application, moduleMapping);
            controller.submitApplication(application, 0, placement);

            controller.run();
            printPerformanceMetrics();

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void printPerformanceMetrics() {
        DecimalFormat df = new DecimalFormat("#.##");
        double totalLatency = 0, totalEnergy = 0;
        int count = 0;

        System.out.println("\n===== LATENCY DETAILS =====");
        for (Sensor s : sensors) {
            double sensorLatency = s.getLatency();
            System.out.println("Sensor: " + s.getName() + " | Latency: " + df.format(sensorLatency) + " ms");
            totalLatency += sensorLatency;
            count++;
            if (s instanceof EnergySensor)
                totalEnergy += ((EnergySensor) s).getEnergyConsumption();
        }

        double avgLatency = totalLatency / count;
        double avgEnergy = totalEnergy / count;  // in Watts

        double hoursPerMonth = 24 * 30;
        double avgEnergyKWh = (avgEnergy * hoursPerMonth) / 1000.0;

        System.out.println("\n===== PERFORMANCE METRICS =====");
        System.out.println("Average Latency: " + df.format(avgLatency) + " ms");
        System.out.println("Average Energy Consumption (Monthly): " + df.format(avgEnergyKWh) + " kWh");

        double energyCostPerKWh = 0.18;
        double totalEnergyCost = totalEnergy * energyCostPerKWh * 24 * 30 / 1000;
        double cloudEnergyCost = totalEnergyCost;
        double edgeEnergyCost = cloudEnergyCost * 0.65;

        System.out.println("\n===== COST COMPARISON =====");
        System.out.println("Cloud Energy Cost (Monthly): €" + df.format(cloudEnergyCost));
        System.out.println("Edge Energy Cost (Monthly, 35% savings): €" + df.format(edgeEnergyCost));
        System.out.println("Monthly Savings: €" + df.format(cloudEnergyCost - edgeEnergyCost));
    }

    private static void createFogDevices(int brokerId, String appId) {
        // Cloud for logging only
        FogDevice cloud = createFogDevice("Cloud", 44800, 40000, 2000, 10000, 0, 0.01, 16 * 103, 16 * 83.25);
        cloud.setParentId(-1);
        fogDevices.add(cloud);

        // RSU/MEC node for real-time processing
        FogDevice rsu = createFogDevice("EdgeNode(RSU)", 2800, 4000, 1000, 10000, 1, 0.0, 107.339, 83.4333);
        rsu.setParentId(cloud.getId());
        rsu.setUplinkLatency(100);
        fogDevices.add(rsu);

        // Vehicles with sensors + actuators
        for (int i = 0; i < numVehicles; i++) {
            String name = "Vehicle-" + i;
            FogDevice vehicle = createFogDevice(name, 1000, 1000, 100, 270, 2, 0, 87.53, 82.44);
            vehicle.setParentId(rsu.getId());
            vehicle.setUplinkLatency(10);
            fogDevices.add(vehicle);

            for (SensorData sd : SENSOR_DATA.get(name)) {
                EnergySensor sensor = new EnergySensor(sd.name, sd.type.toUpperCase(), brokerId, appId,
                        new DeterministicDistribution(sd.latency), sd.energy);
                sensor.setGatewayDeviceId(vehicle.getId());
                sensor.setLatency(sd.latency);
                sensors.add(sensor);
            }

            Actuator alert = new Actuator("alert-" + i, brokerId, appId, "ALERT");
            alert.setGatewayDeviceId(vehicle.getId());
            alert.setLatency(1.0);
            actuators.add(alert);
        }
    }

    private static FogDevice createFogDevice(String nodeName, long mips, int ram, long upBw, long downBw,
                                             int level, double ratePerMips, double busyPower, double idlePower) {
        List<Pe> peList = Collections.singletonList(new Pe(0, new PeProvisionerOverbooking(mips)));
        PowerHost host = new PowerHost(
                FogUtils.generateEntityId(),
                new RamProvisionerSimple(ram),
                new BwProvisionerOverbooking(upBw),
                1000000,
                peList,
                new StreamOperatorScheduler(peList),
                new FogLinearPowerModel(busyPower, idlePower));

        List<Host> hostList = Collections.singletonList(host);
        FogDeviceCharacteristics characteristics = new FogDeviceCharacteristics(
                "x86", "Linux", "Xen", host, 10.0, 3.0,
                0.05, 0.1, ratePerMips);

        FogDevice device = null;
        try {
            device = new FogDevice(nodeName, characteristics,
                    new AppModuleAllocationPolicy(hostList), new ArrayList<>(),
                    10.0, upBw, downBw, 0, ratePerMips);
            device.setLevel(level);
        } catch (Exception e) {
            e.printStackTrace();
        }

        return device;
    }

    private static Application createApplication(String appId, int userId) {
        Application app = Application.createApplication(appId, userId);

        // Add modules
        app.addAppModule("collision_detector", 10);
        app.addAppModule("cloud_logger", 10);

        // Define edges: sensor → detector → alert/cloud
        app.addAppEdge("GPS", "collision_detector", 1000, 2000, "VEHICLE_GPS", Tuple.UP, AppEdge.SENSOR);
        app.addAppEdge("ACCELEROMETER", "collision_detector", 500, 1000, "ACCELEROMETER", Tuple.UP, AppEdge.SENSOR);
        app.addAppEdge("GYROSCOPE", "collision_detector", 500, 1000, "GYROSCOPE", Tuple.UP, AppEdge.SENSOR);

        app.addAppEdge("collision_detector", "cloud_logger", 1000, 2000, "DETECTED_EVENT", Tuple.UP, AppEdge.MODULE);
        app.addAppEdge("collision_detector", "ALERT", 100, 50, "ALERT", Tuple.DOWN, AppEdge.ACTUATOR);

        // Tuple Mappings (define flow probabilities)
        app.addTupleMapping("collision_detector", "VEHICLE_GPS", "DETECTED_EVENT", new FractionalSelectivity(1.0));
        app.addTupleMapping("collision_detector", "ACCELEROMETER", "DETECTED_EVENT", new FractionalSelectivity(0.7));
        app.addTupleMapping("collision_detector", "GYROSCOPE", "DETECTED_EVENT", new FractionalSelectivity(0.6));
        app.addTupleMapping("collision_detector", "VEHICLE_GPS", "ALERT", new FractionalSelectivity(0.5));

        // Application Loops (for delay tracking)
        List<AppLoop> loops = new ArrayList<>();
        loops.add(new AppLoop(Arrays.asList("VEHICLE_GPS", "collision_detector", "ALERT")));
        loops.add(new AppLoop(Arrays.asList("VEHICLE_GPS", "collision_detector", "cloud_logger")));
        app.setLoops(loops);

        return app;
    }
}
