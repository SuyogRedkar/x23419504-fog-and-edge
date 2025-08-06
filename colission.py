import random
import time
import json
from azure.iot.device import IoTHubDeviceClient, Message

# Connection string for Azure IoT Hub
CONNECTION_STRING = "HostName=colission-detector.azure-devices.net;DeviceId=EdgeNode;SharedAccessKey=8hYxAaKUpWT8dve142GJ958IVqmT9wfXT4vu3MYwHUw="

# Sensor definitions for vehicular/fog system
SENSORS = [
    {
        "name": "Vehicle_Gyroscope",
        "type": "gyroscope",
        "unit": "deg/s",
        "normal_range": (-90, 90),
        "critical_threshold": 120,
        "data_frequency": 20,
        "power_usage": 0.04
    },
    {
        "name": "Vehicle_Accelerometer",
        "type": "accelerometer",
        "unit": "m/s²",
        "normal_range": (-5, 5),
        "critical_threshold": 8,
        "data_frequency": 30,
        "power_usage": 0.03
    },
    {
        "name": "Wheel_Gyroscope",
        "type": "gyroscope",
        "unit": "deg/s",
        "normal_range": (-180, 180),
        "critical_threshold": 200,
        "data_frequency": 15,
        "power_usage": 0.05
    },
    {
        "name": "Vehicle_GPS",
        "type": "gps",
        "unit": "m/s",
        "normal_range": (0, 120),
        "critical_threshold": 130,
        "data_frequency": 10,
        "power_usage": 0.02
    },
    {
        "name": "Vehicle_Frame_Accelerometer",
        "type": "accelerometer",
        "unit": "m/s²",
        "normal_range": (-9.8, 9.8),
        "critical_threshold": 12,
        "data_frequency": 25,
        "power_usage": 0.04
    }
]


# Stats tracking
latency_records = {sensor["name"]: [] for sensor in SENSORS}
transmission_counts = {sensor["name"]: 0 for sensor in SENSORS}

# Create IoT Hub client
client = IoTHubDeviceClient.create_from_connection_string(CONNECTION_STRING)

def generate_sensor_data(sensor):
    min_val, max_val = sensor["normal_range"]
    value = random.uniform(min_val, max_val)

    # Inject critical event 5% of the time
    if random.random() < 0.05:
        value = sensor["critical_threshold"] + random.uniform(5, 20)

    return {
        "sensor_name": sensor["name"],
        "sensor_type": sensor["type"],
        "value": round(value, 2),
        "unit": sensor["unit"],
        "timestamp": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "is_alert": abs(value) > sensor["critical_threshold"]
    }

def log_to_file(data):
    with open("colission_log.jsonl", "a") as f:
        f.write(json.dumps(data) + "\n")


def send_to_iot_hub(data):
    start = time.time()
    message = Message(json.dumps(data))
    message.content_encoding = "utf-8"
    message.content_type = "application/json"

    # Add properties for routing/alerts
    if data["is_alert"]:
        message.custom_properties["alert"] = "true"
        message.custom_properties["priority"] = "high"

    client.send_message(message)
    latency = time.time() - start

    latency_records[data["sensor_name"]].append(latency)
    transmission_counts[data["sensor_name"]] += 1
    log_to_file(data)
    print(f"[SENT] {data['sensor_name']} | Value: {data['value']} {data['unit']} | Alert: {data['is_alert']} | Latency: {latency:.3f}s")

def calculate_actual_power(sim_time_sec):
    seconds_month = 60 * 60 * 24 * 30
    months_simulated = sim_time_sec / seconds_month
    stats = {}
    for sensor in SENSORS:
        count = transmission_counts[sensor["name"]]
        if count == 0 or months_simulated == 0:
            stats[sensor["name"]] = 0
        else:
            stats[sensor["name"]] = (count * sensor["power_usage"] / months_simulated) / 1000
    return stats

def report_stats(sim_time):
    print("\nSIMULATION REPORT")
    print(f"Runtime: {sim_time:.2f} seconds\n")

    print("\nActual Power Usage:")
    actual_power = calculate_actual_power(sim_time)
    for name, kwh in actual_power.items():
        print(f"{name}: {kwh:.4f} kWh")

    print("\nLatency (seconds):")
    total_latency = []
    for name, latencies in latency_records.items():
        if latencies:
            avg = sum(latencies) / len(latencies)
            total_latency.extend(latencies)
            print(f"{name}: Avg = {avg:.4f}s")
    if total_latency:
        overall = sum(total_latency) / len(total_latency)
        print(f"\nOverall Avg Latency: {overall:.4f}s")


def main():
    print("Vehicular Sensor Simulation Started\n")

    start_time = time.time()
    try:
        while True:
            for sensor in SENSORS:
                data = generate_sensor_data(sensor)
                send_to_iot_hub(data)
            time.sleep(1)
    except KeyboardInterrupt:
        sim_duration = time.time() - start_time
        print("\nSimulation stopped by user.")
        report_stats(sim_duration)
        client.shutdown()

if __name__ == "__main__":
    main()
