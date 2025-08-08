import streamlit as st
import json
import pandas as pd
import plotly.express as px
from collections import defaultdict
from datetime import datetime

SENSORS = [
    {"name": "Vehicle_Gyroscope", "power_usage": 0.04},
    {"name": "Vehicle_Accelerometer", "power_usage": 0.03},
    {"name": "Wheel_Gyroscope", "power_usage": 0.05},
    {"name": "Vehicle_GPS", "power_usage": 0.02},
    {"name": "Vehicle_Frame_Accelerometer", "power_usage": 0.04}
]

def load_log(filename="colission_log.jsonl"):
    data = []
    try:
        with open(filename, "r") as f:
            for line in f:
                try:
                    obj = json.loads(line)
                    obj["timestamp"] = datetime.strptime(obj["timestamp"], "%Y-%m-%dT%H:%M:%SZ")
                    data.append(obj)
                except Exception:
                    continue
    except FileNotFoundError:
        st.error("Log file not found.")
    return pd.DataFrame(data)

def calculate_power_usage(transmission_counts, sim_time_sec):
    seconds_month = 60 * 60 * 24 * 30
    months_simulated = sim_time_sec / seconds_month if seconds_month else 1
    stats = {}
    for sensor in SENSORS:
        count = transmission_counts.get(sensor["name"], 0)
        if count == 0 or months_simulated == 0:
            stats[sensor["name"]] = 0
        else:
            stats[sensor["name"]] = (count * sensor["power_usage"] / months_simulated) / 1000
    return stats

st.title("Collision Sensor Dashboard")
df = load_log()

if df.empty:
    st.warning("No data to display.")
    st.stop()

transmission_counts = df["sensor_name"].value_counts().to_dict()
alerts_df = df[df["is_alert"] == True]
sim_time_sec = (df["timestamp"].max() - df["timestamp"].min()).total_seconds()

st.subheader("Latest Sensor Values")
latest_df = df.sort_values("timestamp").groupby("sensor_name").tail(1)
st.dataframe(latest_df[["sensor_name", "value", "unit", "timestamp", "is_alert"]].sort_values("sensor_name"))

st.subheader("Transmission Counts per Sensor")
count_df = pd.DataFrame(transmission_counts.items(), columns=["Sensor", "Count"])
fig_count = px.bar(count_df, x="Sensor", y="Count", color="Sensor", title="Transmissions")
st.plotly_chart(fig_count)

st.subheader("Estimated Power Usage (kWh)")
power_dict = calculate_power_usage(transmission_counts, sim_time_sec)
power_df = pd.DataFrame(list(power_dict.items()), columns=["Sensor", "kWh"])
fig_power = px.bar(power_df, x="Sensor", y="kWh", color="Sensor", title="Estimated Power Usage")
st.plotly_chart(fig_power)

st.subheader("Sensor Data Over Time (Recent)")
selected_sensor = st.selectbox("Choose a sensor to plot", df["sensor_name"].unique())
sensor_df = df[df["sensor_name"] == selected_sensor].sort_values("timestamp").tail(100)
fig_line = px.line(sensor_df, x="timestamp", y="value", title=f"{selected_sensor} - Value Over Time")
st.plotly_chart(fig_line)

st.subheader("Alert Distribution")
alert_counts = alerts_df["sensor_name"].value_counts().reset_index()
alert_counts.columns = ["Sensor", "Alerts"]
fig_alerts = px.pie(alert_counts, names="Sensor", values="Alerts", title="Proportion of Alerts per Sensor")
st.plotly_chart(fig_alerts)

with st.expander("Show Raw Data"):
    st.dataframe(df.sort_values("timestamp", ascending=False).reset_index(drop=True))
