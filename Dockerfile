FROM python:3.12.10

WORKDIR /app

# Install Java runtime if needed in future
RUN apt-get update

# Copy Python requirements and scripts
COPY requirements.txt /app/
COPY azure_simulation.py /app/
COPY dashboard.py /app/

# Install Python dependencies
RUN pip install --no-cache-dir -r requirements.txt

# Expose Streamlit default port
EXPOSE 8501

# Command: Run collision simulation first, then Streamlit dashboard
CMD python azure_simulation.py && \
    streamlit run dashboard.py --server.address=0.0.0.0
